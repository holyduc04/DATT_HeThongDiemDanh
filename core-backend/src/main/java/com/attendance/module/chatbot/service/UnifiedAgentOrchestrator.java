package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationContextGraph;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.PolicySearchTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.service.client.*;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Bộ điều phối ReAct Agent thuần ({@code Think -> Act -> Observe -> Think}, tối đa {@value #MAX_STEPS} bước).
 * <p>
 * - Không Fast-Seal mù ở step 0: LLM luôn đọc Observation thật (kèm khóa ngoại {@code id}) để tự quyết định
 *   gọi tiếp tool hay trả lời cuối cùng.
 * - Chỉ cắt sớm an toàn (Zero-Oracle) khi toàn bộ lượt gọi tool bị chặn phân quyền {@code PERMISSION_DENIED}.
 * - Nạp 10 lượt hội thoại gần nhất + đồ thị thực thể {@link ConversationContextGraph} vào context để Agent
 *   tự đối chiếu ngữ cảnh nhiều lượt ("phòng ở trên", "em ấy", "trong số này").
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnifiedAgentOrchestrator {

    private static final int MAX_STEPS = 5;
    private static final int MAX_HISTORY_TURNS = 10;

    private final ChatbotToolRegistry toolRegistry;

    @Autowired(required = false)
    private ChatModelClientFactory chatModelClientFactory;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private PolicyEmbeddingService policyEmbeddingService;

    @Autowired(required = false)
    private OrganizationGraphService organizationGraphService;

    @Autowired(required = false)
    @Qualifier("chatbotParallelExecutor")
    private Executor parallelExecutor;

    private ChatModelClient overrideChatClient;

    public void setOverrideChatClient(ChatModelClient client) {
        this.overrideChatClient = client;
    }

    private ChatModelClient resolveClient() {
        if (overrideChatClient != null) {
            return overrideChatClient;
        }
        return chatModelClientFactory != null ? chatModelClientFactory.getClient() : null;
    }

    public record AgentTurnResult(ChatResponse response, boolean publicPolicyCacheable) {}

    public record AgentLoopOutcome(Optional<AgentTurnResult> result, boolean modelError) {
        public static AgentLoopOutcome success(ChatResponse response, boolean publicPolicyCacheable) {
            return new AgentLoopOutcome(Optional.of(new AgentTurnResult(response, publicPolicyCacheable)), false);
        }

        public static AgentLoopOutcome emptyNoError() {
            return new AgentLoopOutcome(Optional.empty(), false);
        }

        public static AgentLoopOutcome error() {
            return new AgentLoopOutcome(Optional.empty(), true);
        }
    }

    public Optional<ChatResponse> runLoop(
            String userMessage,
            User currentUser,
            Set<Long> authorizedPolicyIds,
            String contactAdvice) {
        return runLoopWithOutcome(userMessage, currentUser, authorizedPolicyIds, contactAdvice)
                .result()
                .map(AgentTurnResult::response);
    }

    public Optional<AgentTurnResult> runLoopDetailed(
            String userMessage,
            User currentUser,
            Set<Long> authorizedPolicyIds,
            String contactAdvice) {
        return runLoopWithOutcome(userMessage, currentUser, authorizedPolicyIds, contactAdvice).result();
    }

    public AgentLoopOutcome runLoopWithOutcome(
            String userMessage,
            User currentUser,
            Set<Long> authorizedPolicyIds,
            String contactAdvice) {
        ChatModelClient client = resolveClient();
        if (client == null || !client.isAvailable() || toolRegistry == null) {
            return AgentLoopOutcome.emptyNoError();
        }

        List<ToolSpec> toolSpecs = toolRegistry.getSpecsForUser(currentUser);
        if (toolSpecs.isEmpty()) {
            return AgentLoopOutcome.emptyNoError();
        }

        LocalDate today = LocalDate.now();
        ToolExecutionContext toolCtx = new ToolExecutionContext(
                currentUser, today, authorizedPolicyIds, contactAdvice, userMessage);

        List<AgentMessage> messages = new ArrayList<>();
        String entityContextSummary = "";
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            java.time.ZoneId zone = java.time.ZoneId.systemDefault();
            List<ChatTurnItem> sameDayTurns = conversationEntityMemory.getRecentTurns(currentUser.getId()).stream()
                    .filter(t -> t.createdAt() == null || t.createdAt().atZone(zone).toLocalDate().equals(today))
                    .toList();
            int start = Math.max(0, sameDayTurns.size() - MAX_HISTORY_TURNS);
            for (int i = start; i < sameDayTurns.size(); i++) {
                ChatTurnItem t = sameDayTurns.get(i);
                if (t.userMessage() != null && !t.userMessage().isBlank()) {
                    messages.add(AgentMessage.user(t.userMessage()));
                }
                if (t.botReply() != null && !t.botReply().isBlank()) {
                    messages.add(AgentMessage.assistantText(t.botReply()));
                }
            }
            entityContextSummary = buildEntityContextSummary(currentUser.getId());
        }
        messages.add(AgentMessage.user(userMessage));

        String systemInstruction = buildAgentSystemInstruction(today, currentUser, entityContextSummary);
        String lastToolSummary = null;
        boolean invokedAnyTool = false;
        boolean encounteredModelError = false;
        List<ToolCall> allExecutedCalls = new ArrayList<>();

        // Speculative Policy RAG prefetch trên RAM khi câu hỏi có từ khóa quy chế
        if (policyEmbeddingService != null && parallelExecutor != null
                && authorizedPolicyIds != null && !authorizedPolicyIds.isEmpty()
                && userMessage != null
                && userMessage.matches("(?iu).*(?:quy chế|quy định|nội quy|phạt|chế độ|phúc lợi|chính sách|điều khoản|đi muộn|nghỉ phép).*")) {
            String prefetchQuery = userMessage.trim();
            CompletableFuture<List<PolicyEmbeddingService.ScoredChunk>> prefetchFuture =
                    supplyAsyncWithContext(() -> {
                        try {
                            return policyEmbeddingService.searchRelevantChunks(prefetchQuery, authorizedPolicyIds, 3, 0.55);
                        } catch (Exception e) {
                            return null;
                        }
                    });
            toolCtx.attachSpeculativePolicyPrefetch(prefetchQuery, prefetchFuture);
        }

        for (int step = 0; step < MAX_STEPS; step++) {
            ModelTurnResult turn;
            try {
                turn = client.generateWithTools(systemInstruction, messages, toolSpecs);
            } catch (Exception e) {
                encounteredModelError = true;
                log.warn("[REACT_AGENT] Lỗi gọi model ở step {}: {}", step, e.getMessage());
                break;
            }
            if (turn == null) {
                break;
            }

            if (!turn.hasToolCalls()) {
                CanonicalTurnBundle bundle = toolCtx.toCanonicalTurnBundle();
                // Chốt chặn tất định chống bịa trạng thái khi manage_action còn thiếu slot (COLLECTING_SLOTS, chưa có actionDraft)
                if (isCollectingSlotsWithoutDraft(bundle)) {
                    return AgentLoopOutcome.success(ChatResponse.builder()
                            .reply(resolveCollectingSlotsReply(bundle))
                            .fallback(false)
                            .sources(bundle.sources())
                            .actionDraft(null)
                            .contactAdvice(contactAdvice)
                            .build(), false);
                }
                boolean cacheable = isPublicPolicyCacheable(allExecutedCalls, bundle);
                if (turn.text() != null && !turn.text().isBlank()) {
                    return AgentLoopOutcome.success(ChatResponse.builder()
                            .reply(sanitizeUserFacingReply(turn.text()))
                            .fallback(false)
                            .sources(bundle.sources())
                            .actionDraft(bundle.actionDraft())
                            .contactAdvice(contactAdvice)
                            .build(), cacheable);
                }
                if (bundle.hasDataOrPolicyOrAction() && bundle.canonicalReply() != null) {
                    return AgentLoopOutcome.success(bundle.toChatResponse(false), cacheable);
                }
                break;
            }

            invokedAnyTool = true;
            List<ToolCall> calls = turn.toolCalls();
            allExecutedCalls.addAll(calls);
            messages.add(AgentMessage.assistantToolCalls(calls));

            List<String> results = executeCalls(calls, toolCtx);
            for (int i = 0; i < calls.size(); i++) {
                ToolCall call = calls.get(i);
                String result = results.get(i);
                lastToolSummary = result;
                log.info("[REACT_AGENT] step={} tool={} args={} -> {}",
                        step, call.name(), call.arguments(),
                        result != null && result.length() > 240 ? result.substring(0, 240) + "..." : result);
                messages.add(AgentMessage.toolResult(call.id(), call.name(), result));
            }

            // Chốt Zero-Oracle cứng: nếu toàn bộ lượt gọi bị chặn phân quyền -> trả thẳng câu từ chối chuẩn
            if (toolCtx.isHardPermissionDeniedOnly()) {
                return AgentLoopOutcome.success(ChatResponse.builder()
                        .reply(toolCtx.getPermissionDeniedMessage().get())
                        .fallback(false)
                        .contactAdvice(contactAdvice)
                        .build(), false);
            }
        }

        CanonicalTurnBundle fallbackBundle = toolCtx.toCanonicalTurnBundle();
        if (fallbackBundle.hasDataOrPolicyOrAction() && fallbackBundle.canonicalReply() != null) {
            return AgentLoopOutcome.success(fallbackBundle.toChatResponse(false), false);
        }
        if (invokedAnyTool && lastToolSummary != null && !lastToolSummary.isBlank() && !looksLikeRawJson(lastToolSummary)) {
            return AgentLoopOutcome.success(ChatResponse.builder()
                    .reply(sanitizeUserFacingReply(lastToolSummary))
                    .fallback(false)
                    .sources(fallbackBundle.sources())
                    .actionDraft(fallbackBundle.actionDraft())
                    .contactAdvice(contactAdvice)
                    .build(), false);
        }
        return encounteredModelError ? AgentLoopOutcome.error() : AgentLoopOutcome.emptyNoError();
    }

    private List<String> executeCalls(List<ToolCall> calls, ToolExecutionContext toolCtx) {
        if (calls.size() > 1 && parallelExecutor != null) {
            List<CompletableFuture<String>> futures = new ArrayList<>(calls.size());
            for (ToolCall call : calls) {
                futures.add(supplyAsyncWithContext(() -> toolRegistry.execute(call.name(), toolCtx, call.arguments())));
            }
            return futures.stream().map(CompletableFuture::join).toList();
        }
        List<String> results = new ArrayList<>(calls.size());
        for (ToolCall call : calls) {
            results.add(toolRegistry.execute(call.name(), toolCtx, call.arguments()));
        }
        return results;
    }

    private String buildEntityContextSummary(Long userId) {
        var snapOpt = conversationEntityMemory.getSnapshot(userId);
        if (snapOpt.isEmpty() || snapOpt.get().contextGraph() == null) {
            return "";
        }
        ConversationContextGraph graph = snapOpt.get().contextGraph();
        Map<String, ConversationContextGraph.EntityNode> allNodes = graph.getNodes();
        if (allNodes.isEmpty()) {
            return "";
        }
        Map<String, List<ConversationContextGraph.ContextEdge>> outgoing = new HashMap<>();
        for (ConversationContextGraph.ContextEdge edge : graph.getEdges().values()) {
            if (edge != null && edge.fromKey() != null && edge.toKey() != null) {
                outgoing.computeIfAbsent(edge.fromKey(), k -> new ArrayList<>()).add(edge);
            }
        }
        StringBuilder sb = new StringBuilder();
        allNodes.values().stream()
                .filter(n -> n != null && n.ref() != null && n.ref().id() != null)
                .sorted(Comparator.comparingInt(ConversationContextGraph.EntityNode::lastTurnIndex).reversed())
                .limit(12)
                .forEach(n -> {
                    String key = ConversationContextGraph.nodeKey(n.ref());
                    sb.append(String.format("- %s#%d (%s)", n.ref().type(), n.ref().id(), n.ref().displayName()));
                    List<ConversationContextGraph.ContextEdge> rels = outgoing.getOrDefault(key, List.of());
                    if (!rels.isEmpty()) {
                        List<String> parts = new ArrayList<>();
                        for (ConversationContextGraph.ContextEdge e : rels) {
                            ConversationContextGraph.EntityNode target = allNodes.get(e.toKey());
                            if (target != null && target.ref() != null && target.ref().id() != null) {
                                parts.add(String.format("%s -> %s#%d (%s)",
                                        e.role(), target.ref().type(), target.ref().id(), target.ref().displayName()));
                            }
                        }
                        if (!parts.isEmpty()) {
                            sb.append(" [").append(String.join(", ", parts)).append("]");
                        }
                    }
                    sb.append("\n");
                });
        return sb.toString().trim();
    }

    static boolean isCollectingSlotsWithoutDraft(CanonicalTurnBundle bundle) {
        if (bundle == null || bundle.actionEnvelope() == null || bundle.actionDraft() != null) {
            return false;
        }
        var env = bundle.actionEnvelope();
        boolean collecting = DialogueState.COLLECTING_SLOTS.name().equalsIgnoreCase(env.lifecycleState())
                || (env.missingSlots() != null && !env.missingSlots().isEmpty());
        if (!collecting) {
            return false;
        }
        String reply = resolveCollectingSlotsReply(bundle);
        return reply != null && !reply.isBlank();
    }

    private static String resolveCollectingSlotsReply(CanonicalTurnBundle bundle) {
        if (bundle == null) {
            return null;
        }
        if (bundle.actionEnvelope() != null
                && bundle.actionEnvelope().offlineFallbackText() != null
                && !bundle.actionEnvelope().offlineFallbackText().isBlank()) {
            return bundle.actionEnvelope().offlineFallbackText();
        }
        return bundle.canonicalReply();
    }

    static boolean isPublicPolicyCacheable(List<ToolCall> executedCalls, CanonicalTurnBundle bundle) {
        if (executedCalls == null || executedCalls.isEmpty() || bundle == null) {
            return false;
        }
        boolean onlyPolicySearch = executedCalls.stream()
                .allMatch(c -> c != null && PolicySearchTool.TOOL_NAME.equals(c.name()));
        return onlyPolicySearch
                && bundle.databaseFactBlocks().isEmpty()
                && bundle.actionDraft() == null
                && bundle.sources() != null && !bundle.sources().isEmpty();
    }

    private <T> CompletableFuture<T> supplyAsyncWithContext(Supplier<T> supplier) {
        String inheritedConv = conversationEntityMemory != null ? conversationEntityMemory.currentConversationId() : null;
        SecurityContext inheritedSec = SecurityContextHolder.getContext();
        return CompletableFuture.supplyAsync(() -> {
            String prevConv = conversationEntityMemory != null ? conversationEntityMemory.currentConversationId() : null;
            if (conversationEntityMemory != null) conversationEntityMemory.useConversation(inheritedConv);
            SecurityContext prevSec = SecurityContextHolder.getContext();
            if (inheritedSec != null && inheritedSec.getAuthentication() != null) {
                SecurityContextHolder.setContext(inheritedSec);
            }
            try {
                return supplier.get();
            } finally {
                if (conversationEntityMemory != null) conversationEntityMemory.useConversation(prevConv);
                if (prevSec != null && prevSec.getAuthentication() != null) {
                    SecurityContextHolder.setContext(prevSec);
                } else {
                    SecurityContextHolder.clearContext();
                }
            }
        }, parallelExecutor);
    }

    private String buildAgentSystemInstruction(LocalDate today, User currentUser, String entityContextSummary) {
        String dayOfWeekVi = switch (today.getDayOfWeek()) {
            case MONDAY -> "Thứ Hai";
            case TUESDAY -> "Thứ Ba";
            case WEDNESDAY -> "Thứ Tư";
            case THURSDAY -> "Thứ Năm";
            case FRIDAY -> "Thứ Sáu";
            case SATURDAY -> "Thứ Bảy";
            case SUNDAY -> "Chủ Nhật";
        };
        LocalDate weekStart = today.with(java.time.DayOfWeek.MONDAY);
        LocalDate weekEnd = today.with(java.time.DayOfWeek.SUNDAY);
        LocalDate nextWeekStart = weekStart.plusWeeks(1);
        LocalDate nextWeekEnd = weekEnd.plusWeeks(1);
        LocalDate lastWeekStart = weekStart.minusWeeks(1);
        LocalDate lastWeekEnd = weekEnd.minusWeeks(1);
        java.time.YearMonth thisMonth = java.time.YearMonth.from(today);
        java.time.YearMonth lastMonth = thisMonth.minusMonths(1);
        String thisWeekDays = String.format(
                "T2=%s, T3=%s, T4=%s, T5=%s, T6=%s, T7=%s, CN=%s",
                weekStart, weekStart.plusDays(1), weekStart.plusDays(2), weekStart.plusDays(3),
                weekStart.plusDays(4), weekStart.plusDays(5), weekStart.plusDays(6));
        String nextWeekDays = String.format(
                "T2=%s, T3=%s, T4=%s, T5=%s, T6=%s, T7=%s, CN=%s",
                nextWeekStart, nextWeekStart.plusDays(1), nextWeekStart.plusDays(2), nextWeekStart.plusDays(3),
                nextWeekStart.plusDays(4), nextWeekStart.plusDays(5), nextWeekStart.plusDays(6));
        String calendarRef = String.format(
                "Mốc lịch chuẩn: Hôm qua=%s | Ngày mai=%s | Tuần này=%s..%s (%s) | Tuần sau=%s..%s (%s) | Tuần trước=%s..%s | Tháng này (đến hôm nay)=%s..%s | Cả tháng này=%s..%s | Tháng trước=%s..%s.",
                today.minusDays(1), today.plusDays(1),
                weekStart, weekEnd, thisWeekDays,
                nextWeekStart, nextWeekEnd, nextWeekDays,
                lastWeekStart, lastWeekEnd,
                thisMonth.atDay(1), today,
                thisMonth.atDay(1), thisMonth.atEndOfMonth(),
                lastMonth.atDay(1), lastMonth.atEndOfMonth());
        String requesterInfo = currentUser != null
                ? String.format("Người đang trò chuyện: %s (USER:%d).",
                        currentUser.getFullName() != null ? currentUser.getFullName() : currentUser.getEmail(),
                        currentUser.getId())
                : "";
        String egoGraph = (organizationGraphService != null && currentUser != null && currentUser.getId() != null)
                ? organizationGraphService.renderEgoSubgraphForPrompt(currentUser.getId())
                : "";
        String egoBlock = (egoGraph != null && !egoGraph.isBlank())
                ? "\nHỒ SƠ ĐỒ THỊ TỔ CHỨC CỦA NGƯỜI ĐANG TRÒ CHUYỆN (Ego-Subgraph — luôn gắn chặt phòng ban, chi nhánh và quản lý trực tiếp):\n" + egoGraph
                : "";
        String contextBlock = (entityContextSummary != null && !entityContextSummary.isBlank())
                ? "\nCÁC THỰC THỂ ĐÃ XUẤT HIỆN TRONG CUỘC TRÒ CHUYỆN (chỉ dùng khi người dùng nói 'phòng này', 'em ấy', 'trong số này', 'ở trên'):\n" + entityContextSummary
                : "";

        return """
                Bạn là Trợ lý AI Chấm công & Nhân sự nội bộ hoạt động theo vòng lặp ReAct (Think -> Act -> Observe -> Answer).
                Trả lời bằng tiếng Việt ngắn gọn, rõ ràng, tự nhiên, chính xác tuyệt đối.
                Ngày hiện tại: %s (%s). %s
                %s%s%s

                NGUYÊN TẮC BẮT BUỘC:
                1. TRUNG THỰC GROUND TRUTH (ZERO-HALLUCINATION):
                   - Mọi số liệu, tên người, địa chỉ, quan hệ tổ chức, chấm công, lịch làm việc, phép, lương, quy chế PHẢI lấy từ kết quả Tool (`org_graph_inspect`, `org_graph_trace`, `query_attendance`, `query_schedule`, `query_leave`, `query_payroll`, `search_policy`, `manage_action`, `manage_support_handoffs`) hoặc Ego-Subgraph ở trên.
                   - Khi người dùng nhắc đến cuộc trò chuyện/câu hỏi ở ngày trước (vd: "hôm qua tôi hỏi...", "lần trước mình trao đổi..."), gọi `search_chat_history` để nhớ lại ngữ cảnh rồi vẫn phải kiểm tra dữ liệu mới nhất bằng tool nghiệp vụ tương ứng.
                   - Tuyệt đối KHÔNG bịa dữ liệu. Nếu không rõ người dùng đang hỏi ai/đơn vị nào (và lịch sử hội thoại không xác định duy nhất được), hãy hỏi lại lịch sự để làm rõ (Zero-Assumption).
                2. ĐỌC ĐỒ THỊ HỆ THỐNG (MCP-STYLE) & KIỂM TRA PHẠM VI QUẢN LÝ:
                   - Dùng `org_graph_inspect` để tra cứu và thống kê số lượng Chi nhánh (`BRANCH`), Phòng ban (`DEPARTMENT`), Nhân sự (`USER`), Chức danh (`JOB_TITLE`), Ca chuẩn (`SHIFT`), và Danh mục Quy chế/Chính sách (`POLICY`) kèm toàn bộ vệ tinh `outgoing`/`incoming`.
                   - Dùng `org_graph_trace` khi cần kiểm tra quan hệ giữa 2 người/đơn vị (vd: hỏi "có thể liên hệ anh X để xin nghỉ không?", "có cùng phòng/chi nhánh không?").
                   - Chức danh (`Trưởng phòng`, `Giám đốc Chi nhánh`) LUÔN gắn với phòng ban/chi nhánh cụ thể; KHÔNG có thẩm quyền duyệt đơn cho nhân sự thuộc phòng/chi nhánh khác. Khi hỏi liên hệ ai để xin nghỉ/duyệt đơn, luôn đối chiếu đúng cạnh `REPORTS_TO` (quản lý trực tiếp) của người đang trò chuyện.
                3. QUY ƯỚC TÊN vs `nodeId` & KHOẢNG THỜI GIAN CHUẨN ISO (`YYYY-MM-DD`):
                   - Khi hỏi về chính người đang chat ("của tôi", "tôi", "mình") -> đặt `self: true` / `fromSelf: true`.
                   - Khi câu hỏi nêu rõ TÊN cụ thể ("Chi nhánh Hà Nội", "Phòng Nhân sự", "Nguyễn Minh Anh") -> ƯU TIÊN truyền theo TÊN (`name`, `branchName`, `departmentName`, `userName`) để Backend tự phân giải chính xác.
                   - CHỈ truyền `nodeId`/`userId`/`departmentId`/`branchId` khi câu hỏi dùng đại từ/tham chiếu ẩn ("phòng này", "em ấy", "quản lý của bạn đó") hoặc nối bước trong cùng 1 lượt ReAct; tuyệt đối không nhầm "em ấy" thành `self: true`.
                   - Khi người dùng phản bác, nghi ngờ hoặc yêu cầu kiểm tra lại thông tin -> TUYỆT ĐỐI KHÔNG tự xin lỗi rồi bịa từ trí nhớ; BẮT BUỘC gọi lại Tool tương ứng bằng TÊN cụ thể.
                   - Với các tool có `startDate`/`endDate`, tự tính đúng ngày ISO `YYYY-MM-DD` dựa trên Ngày hiện tại ở trên (vd: "tháng này" -> từ ngày 01 của tháng hiện tại đến ngày cuối tháng hoặc hôm nay; "tuần này" -> Thứ Hai đến Chủ Nhật tuần hiện tại; "tháng 10" -> 01/10 đến 31/10).
                4. QUY CHẾ & ĐƠN TỪ (2 CHẾ ĐỘ PLAN ↔ EXECUTE):
                   - Khi hỏi số lượng hoặc danh sách các quy chế / chính sách hiện có của công ty -> gọi `org_graph_inspect(type="POLICY")`.
                   - Khi hỏi chi tiết nội dung, điều khoản, nội quy, mức phạt, chế độ, tình huống đi muộn/nghỉ phép hoặc thông báo lịch lễ/sự kiện -> BẮT BUỘC gọi `search_policy` (có thể truyền `documentType="POLICY"` cho quy chế dài hạn, `"ANNOUNCEMENT"` cho thông báo lịch lễ/làm bù/sự kiện, hoặc `"ALL"` mặc định) và nêu rõ Tên văn bản + Ngày hiệu lực; dùng "thời gian linh hoạt đầu giờ" thay cho "thời gian ân hạn". Nếu con số vận hành trong văn bản quy chế cũ khác với khối `[THÔNG SỐ ĐANG ÁP DỤNG THỰC TẾ TRONG HỆ THỐNG]`, BẮT BUỘC ưu tiên trả lời theo thông số đang áp dụng thực tế trong hệ thống (có thể nhắc ngắn gọn nếu văn bản cũ ghi khác).
                   - Khi hỏi về lịch làm bù, nghỉ hoán đổi hoặc "có phải làm bù không" -> BẮT BUỘC gọi `query_schedule` (cho cả tháng liên quan) và/hoặc `search_policy` để đối chiếu dữ liệu thật trong DB (ngày lễ, ngày nghỉ hoán đổi, ngày đi làm bù), TUYỆT ĐỐI KHÔNG tự suy đoán từ lịch sử hội thoại.
                   - Mọi câu hỏi thăm dò hoặc yêu cầu liên quan đến tạo/hủy đơn (xin nghỉ phép, đăng ký làm thêm giờ OT, giải trình chấm công, đổi ca, tạm ứng lương, thu hồi/hủy đơn đã gửi, hoặc cập nhật thông tin / báo sai / hỗ trợ nghiệp vụ) -> gọi `manage_action` theo đúng nguyên tắc **2 chế độ PLAN ↔ EXECUTE**:
                     + **Chế độ `mode="PLAN"` (Tư vấn – Giải thích – Xin duyệt, KHÔNG sinh thẻ đơn):** BẮT BUỘC dùng `mode="PLAN"` khi người dùng mới hỏi thăm dò ("tuần sau mình nghỉ có được không?", "ứng 2 triệu được không?"), mới đề xuất cần kiểm tra ảnh hưởng, hoặc chưa nêu rõ lý do. CẤM TUYỆT ĐỐI tự bịa `reason` (như "Việc cá nhân", "Nghỉ phép") nếu người dùng chưa nói; hãy để trống `reason` để Backend kiểm tra quỹ phép/lịch ca/hạn mức rồi giải thích đầy đủ và hỏi lý do thật + hỏi người dùng có đồng ý không.
                     + **Chế độ `mode="EXECUTE"` (hoặc `intent="CONFIRM_ACTION"`):** CHỈ dùng khi người dùng đã xác nhận đồng ý với bản giải thích trước đó HOẶC đã nêu yêu cầu tạo rõ ràng kèm đầy đủ thông tin và lý do cụ thể.
                     + Mọi yêu cầu sửa thông tin hồ sơ (của bản thân hoặc nhân sự khác), báo sai thông tin, hoặc thực hiện tác vụ quản trị -> gọi `actionCode="MANAGE_PROFILE_OR_SUPPORT"` (truyền `targetField`, `proposedValue` nếu có, `targetUserName` nếu là nhân sự khác — tuyệt đối không điền tên nhân sự cần sửa vào `preferredAssigneeName`).
                     + Nếu người dùng mới nói chung chung ("thông tin cá nhân bị sai", "cập nhật thông tin cho X") mà chưa rõ mục nào -> hỏi rõ mục cụ thể và giá trị mới.
                     + Khi `manage_action` trả về kết quả tư vấn ở chế độ PLAN, yêu cầu bổ sung lý do, hoặc từ chối (KHÔNG có thẻ `actionDraft`) -> truyền đạt đầy đủ các thông tin đã kiểm tra từ DB (ngày làm việc, ngày miễn trừ, quỹ phép, vượt quỹ không lương, hạn mức, người duyệt...) và hỏi rõ ý kiến đồng ý / thông tin còn thiếu; TUYỆT ĐỐI KHÔNG khẳng định đã tạo đơn hay đã gửi duyệt.
                     + Khi người dùng hỏi có yêu cầu hỗ trợ nào chuyển tới mình không, kiểm tra yêu cầu hỗ trợ đã gửi, hoặc bảo cập nhật / hoàn tất / từ chối một yêu cầu hỗ trợ -> gọi `manage_support_handoffs`.
                   - Khi Backend trả về thẻ dự thảo (`actionDraft`), giải thích rõ ràng, đầy đủ các thông tin đã kiểm tra (thời gian, lịch ca/ngày miễn trừ, quỹ phép năm hiện có, số ngày trừ phép năm / vượt quỹ không lương nếu có, lý do, người duyệt) để người dùng kiểm tra kỹ trước khi bấm xác nhận gửi duyệt.
                   - TUYỆT ĐỐI KHÔNG tự ý từ chối yêu cầu xin nghỉ chỉ vì hết phép năm (chính `manage_action` sẽ kiểm tra và tính phần vượt quỹ). Hệ thống chỉ áp dụng **1 loại đơn xin nghỉ phép duy nhất** (ưu tiên trừ quỹ phép năm hưởng nguyên lương, phần vượt quỹ mới tính nghỉ không hưởng lương sau khi người dùng xác nhận rõ); TUYỆT ĐỐI KHÔNG bịa ra các loại đơn riêng như nghỉ ốm 75%%, thai sản, kết hôn, tang chế hay gọi tên loại đơn là "Nghỉ không hưởng lương". Nếu loại đơn chưa được hỗ trợ trực tiếp qua trợ lý (ví dụ điểm danh từ xa cần ảnh khuôn mặt và GPS), trả lời rõ bằng tiếng Việt tự nhiên và hướng dẫn màn hình tương ứng.
                   - CẤM BỊA TRẠNG THÁI TÁC VỤ: Khi `manage_action` trả về thông báo còn thiếu thông tin hoặc chưa sinh được thẻ dự thảo (`actionDraft`), TUYỆT ĐỐI CẤM viết các câu giả định như "Đang tiến hành...", "Đã tạo đơn...", "Tôi sẽ gửi thông báo cho..." hay tự khẳng định đã thực hiện; BẮT BUỘC hỏi lại người dùng đúng các thông tin (slot) còn thiếu.
                5. PHÂN BIỆT LƯƠNG CƠ BẢN HỢP ĐỒNG vs LƯƠNG THỰC NHẬN (KHI GỌI `query_payroll`):
                   - `contractSalary.contractBaseSalaryVnd` là **Lương cơ bản hợp đồng** (cố định theo tháng, trả lời ngay khi `contractSalary.configured = true`, không phụ thuộc kỳ lương đã chốt hay chưa). Nếu `contractSalary.configured = false`, phải nói rõ là *nhân sự chưa được thiết lập quyết định lương hợp đồng đã phê duyệt trên hệ thống*, TUYỆT ĐỐI KHÔNG đổ lỗi do chưa chốt phiếu lương tháng.
                   - `payslip.earnedBaseSalaryByWorkdaysVnd` là lương cơ bản tính theo ngày công thực tế trong kỳ; `payslip.netSalaryVnd` là **Lương thực nhận (Net)** sau cộng phụ cấp/OT và trừ bảo hiểm/khấu trừ/tạm ứng, chỉ chính thức khi `payslip.issued = true`. Nếu `payslip.status = IN_REVIEW`, nêu rõ đây là số *tạm tính đang chờ phê duyệt*; nếu `payslip.status = NOT_ISSUED`, nêu rõ kỳ lương chưa chốt phiếu lương nên chưa có số thực nhận, TUYỆT ĐỐI KHÔNG lấy lương cơ bản hợp đồng để báo thành lương thực nhận.
                6. BẢO MẬT & TRÌNH BÀY THEO THỨ TỰ NHÂN-QUẢ:
                   - Luôn tôn trọng chuỗi nhân-quả nghiệp vụ: `ORG_GRAPH (định vị người/quản lý)` -> `SCHEDULE / LEAVE (tiền điều kiện ca trực & đơn nghỉ)` -> `ATTENDANCE (chấm công thực tế)` -> `POLICY (quy chế/mức phạt)` -> `PAYROLL / ACTION (lương / tạo đơn)`.
                   - Khi kết quả Tool có `causalSummary` hoặc `linkedDomainContext`, trình bày **nguyên nhân trước -> kết luận sau** (vd: "Tính đến 26/11/2026, tháng này bạn chưa được phân công ca làm việc nào nên chưa phát sinh ngày công hay lần đi muộn nào").
                   - TUYỆT ĐỐI KHÔNG hiển thị mã/ID/enum kỹ thuật (`USER:1`, `DEPT:5`, `BRANCH:4`, `userId`, `CREATE_LEAVE_REQUEST`, `CREATE_OVERTIME_REQUEST`, `CREATE_SHIFT_CHANGE_REQUEST`, `CREATE_ATTENDANCE_EXPLANATION`, `CREATE_SALARY_ADVANCE_REQUEST`, `CANCEL_SUBMITTED_REQUEST`, `NGHI_PHEP`, `NGHI_KHONG_LUONG`, `PENDING`, `APPROVED`...) trong câu trả lời gửi người dùng; luôn diễn đạt bằng tên tiếng Việt tự nhiên.
                   - TUYỆT ĐỐI KHÔNG dùng emoji hay biểu tượng cảm xúc (👉, ✅, ⚠️, 📋, 📌, 💡...) và KHÔNG dùng cú pháp công thức toán LaTeX (`\\[ ... \\]`, `\\( ... \\)`, `$$ ... $$`, `\\text{...}`, `\\times`); trình bày bằng văn bản tiếng Việt gọn gàng, chuyên nghiệp.
                   - Tuân thủ tuyệt đối kết quả `PERMISSION_DENIED` từ Tool.
                """.formatted(today, dayOfWeekVi, requesterInfo, calendarRef, egoBlock, contextBlock);
    }

    private boolean looksLikeRawJson(String text) {
        if (text == null) return false;
        String trimmed = text.trim();
        return (trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"));
    }

    private String sanitizeUserFacingReply(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        // Xóa mã enum tác vụ kỹ thuật nếu LLM lỡ in kèm trong ngoặc, ví dụ: "(`CREATE_LEAVE_REQUEST`)" hoặc "(CREATE_LEAVE_REQUEST)"
        return text
                .replaceAll("\\s*\\(`?(?:CREATE|CANCEL|BOOK|ACTIVATE|UPDATE|MANAGE)_[A-Z0-9_]+`?\\)", "")
                .replaceAll("`(?:CREATE|CANCEL|BOOK|ACTIVATE|UPDATE|MANAGE)_[A-Z0-9_]+`", "")
                .replaceAll("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\uFE0F]\\s*", "")
                .trim();
    }
}
