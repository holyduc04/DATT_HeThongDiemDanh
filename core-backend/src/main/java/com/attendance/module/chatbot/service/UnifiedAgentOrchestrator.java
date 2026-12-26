package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationContextGraph;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DialogueState;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.engine.meta.ProposeApiActionTool;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.DomainGraphQueryTool;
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

    private static final int MAX_STEPS = 6;
    private static final int MAX_HISTORY_TURNS = 10;

    /**
     * Bản đồ ràng buộc Plan-before-Execute (Cách A):
     * Trước khi gọi {@code propose_api_action} cho một nghiệp vụ, Agent BẮT BUỘC phải đã gọi
     * các Read Tool tương ứng để đọc dữ liệu thật trong DB (lịch ca, ngày nghỉ tuần, quỹ phép, công, lương).
     */
    private static final Map<String, List<String>> REQUIRED_READ_TOOLS_BY_OPERATION = Map.of(
            "create_leave_request", List.of("query_schedule", "query_leave"),
            "create_overtime_request", List.of("query_schedule", "query_leave"),
            "create_shift_change_request", List.of("query_schedule"),
            "create_attendance_correction", List.of("query_attendance"),
            "create_salary_advance", List.of("query_payroll"),
            "cancel_leave_or_overtime_request", List.of("query_leave"),
            "cancel_shift_change_request", List.of("query_schedule"),
            "cancel_attendance_correction", List.of("query_attendance"),
            "cancel_salary_advance", List.of("query_payroll")
    );

    private final ChatbotToolRegistry toolRegistry;

    @Autowired(required = false)
    private ChatModelClientFactory chatModelClientFactory;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private com.attendance.module.chatbot.repository.ChatbotActionJobRepository chatbotActionJobRepository;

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

        List<ToolSpec> toolSpecs = toolRegistry.getSpecsForChatAgent(currentUser);
        if (toolSpecs == null || toolSpecs.isEmpty()) {
            toolSpecs = toolRegistry.getSpecsForUser(currentUser);
        }
        if (toolSpecs == null || toolSpecs.isEmpty()) {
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
        String lastActionBlockedReason = null;
        boolean invokedAnyTool = false;
        boolean encounteredModelError = false;
        List<ToolCall> allExecutedCalls = new ArrayList<>();
        Set<String> completedReadTools = new HashSet<>();
        String trackedTargetDate = null;
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
            if (snapOpt.isPresent()) {
                var snap = snapOpt.get();
                if (snap.completedReadTools() != null) {
                    completedReadTools.addAll(snap.completedReadTools());
                }
                trackedTargetDate = snap.precheckTargetDate();
            }
        }
        Set<String> availableToolNames = new HashSet<>();
        for (ToolSpec spec : toolSpecs) {
            if (spec != null && spec.name() != null) {
                availableToolNames.add(spec.name());
            }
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
                boolean collectingWithoutDraft = isCollectingSlotsWithoutDraft(bundle);
                boolean cacheable = !collectingWithoutDraft && isPublicPolicyCacheable(allExecutedCalls, bundle);
                if (turn.text() != null && !turn.text().isBlank()) {
                    String naturalReply = sanitizeUserFacingReply(turn.text());
                    // Output Guardrail: cấm tuyệt đối LLM bịa "đã tạo/đã gửi đơn" khi không có actionDraft
                    if (bundle.actionDraft() == null && looksLikePrematureClaim(naturalReply)) {
                        if (lastActionBlockedReason != null) {
                            naturalReply = "Chưa thể tạo đơn vì: " + lastActionBlockedReason;
                        } else if (collectingWithoutDraft) {
                            naturalReply = resolveCollectingSlotsReply(bundle);
                        } else {
                            naturalReply = "Hiện chưa có thẻ xác nhận đơn nào được tạo trên hệ thống. Bạn vui lòng kiểm tra và xác nhận lại thông tin để mình chuẩn bị thẻ gửi duyệt.";
                        }
                    }
                    return AgentLoopOutcome.success(ChatResponse.builder()
                            .reply(naturalReply)
                            .fallback(false)
                            .sources(bundle.sources())
                            .actionDraft(collectingWithoutDraft ? null : bundle.actionDraft())
                            .contactAdvice(contactAdvice)
                            .build(), cacheable);
                }
                if (collectingWithoutDraft) {
                    return AgentLoopOutcome.success(ChatResponse.builder()
                            .reply(resolveCollectingSlotsReply(bundle))
                            .fallback(false)
                            .sources(bundle.sources())
                            .actionDraft(null)
                            .contactAdvice(contactAdvice)
                            .build(), false);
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

            // Nếu LLM nhảy thẳng sang propose_api_action (hoặc bất kỳ tool nào) cho 1 ngày KHÁC precheckTargetDate cũ -> xóa precheck cũ TRƯỚC khi kiểm tra PLAN_GUARD
            for (ToolCall call : calls) {
                String callDate = extractTargetDateArg(call);
                if (callDate != null && trackedTargetDate != null && !callDate.equals(trackedTargetDate)) {
                    completedReadTools.clear();
                    trackedTargetDate = callDate;
                    break;
                }
            }

            List<String> results = executeCalls(calls, toolCtx, completedReadTools, availableToolNames);
            for (int i = 0; i < calls.size(); i++) {
                ToolCall call = calls.get(i);
                String result = results.get(i);
                if (result != null && !result.startsWith("PLAN_GUARD:") && !result.startsWith("PERMISSION_DENIED:")) {
                    String callDate = extractTargetDateArg(call);
                    if (callDate != null && trackedTargetDate != null && !callDate.equals(trackedTargetDate)) {
                        // Người dùng đổi sang ngày mục tiêu mới -> reset trạng thái precheck cũ
                        completedReadTools.clear();
                    }
                    if (callDate != null) {
                        trackedTargetDate = callDate;
                    }
                    completedReadTools.add(call.name());
                    recordCompletedDomainsFromGraphCall(call, completedReadTools);
                }
                lastToolSummary = result;
                if (result != null && result.startsWith("ACTION_BLOCKED:")) {
                    lastActionBlockedReason = result.substring("ACTION_BLOCKED:".length()).trim();
                }
                log.info("[REACT_AGENT] step={} tool={} args={} -> {}",
                        step, call.name(), call.arguments(),
                        result != null && result.length() > 240 ? result.substring(0, 240) + "..." : result);
                messages.add(AgentMessage.toolResult(call.id(), call.name(), result));
            }
            if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
                conversationEntityMemory.recordPrecheckState(currentUser.getId(), completedReadTools, trackedTargetDate);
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

    private List<String> executeCalls(
            List<ToolCall> calls,
            ToolExecutionContext toolCtx,
            Set<String> completedReadTools,
            Set<String> availableToolNames) {
        if (calls.size() > 1 && parallelExecutor != null) {
            List<CompletableFuture<String>> futures = new ArrayList<>(calls.size());
            for (ToolCall call : calls) {
                futures.add(supplyAsyncWithContext(() -> executeSingleCallWithGuard(call, toolCtx, completedReadTools, availableToolNames)));
            }
            return futures.stream().map(CompletableFuture::join).toList();
        }
        List<String> results = new ArrayList<>(calls.size());
        for (ToolCall call : calls) {
            results.add(executeSingleCallWithGuard(call, toolCtx, completedReadTools, availableToolNames));
        }
        return results;
    }

    private String executeSingleCallWithGuard(
            ToolCall call,
            ToolExecutionContext toolCtx,
            Set<String> completedReadTools,
            Set<String> availableToolNames) {
        String guardBlock = checkPlanBeforeExecuteGuard(call, completedReadTools, availableToolNames);
        if (guardBlock != null) {
            return guardBlock;
        }
        return toolRegistry.execute(call.name(), toolCtx, call.arguments());
    }

    public static String checkPlanBeforeExecuteGuard(
            ToolCall call,
            Set<String> completedReadTools,
            Set<String> availableToolNames) {
        if (call == null || !ProposeApiActionTool.TOOL_NAME.equals(call.name())) {
            return null;
        }
        Map<String, Object> args = call.arguments();
        String opId = args != null && args.get("operationId") != null
                ? String.valueOf(args.get("operationId")).trim()
                : "";
        List<String> required = REQUIRED_READ_TOOLS_BY_OPERATION.get(opId);
        if (required == null || required.isEmpty()) {
            return null;
        }
        boolean unifiedGraphAvailable = availableToolNames != null
                && availableToolNames.contains(DomainGraphQueryTool.TOOL_NAME);
        List<String> missing = required.stream()
                .filter(tool -> unifiedGraphAvailable || availableToolNames == null || availableToolNames.contains(tool))
                .filter(tool -> completedReadTools == null || !completedReadTools.contains(tool))
                .toList();
        if (missing.isEmpty()) {
            return null;
        }
        if (unifiedGraphAvailable) {
            List<String> missingFocus = missing.stream()
                    .map(UnifiedAgentOrchestrator::legacyToolToDomain)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            return "PLAN_GUARD: Trước khi đề xuất tạo/hủy đơn [" + opId + "], bạn BẮT BUỘC phải gọi `"
                    + DomainGraphQueryTool.TOOL_NAME + "` với focus=" + missingFocus
                    + " (nhớ truyền đúng date/startDate và year) để kiểm tra dữ liệu thật trong DB. "
                    + "Sau khi nhận kết quả: nếu ngày yêu cầu là ngày nghỉ/không hợp lệ thì giải thích trực tiếp; "
                    + "nếu hợp lệ VÀ người dùng đã xác nhận/đồng ý ở lịch sử hội thoại thì GỌI NGAY `propose_api_action` ở bước tiếp theo để tạo thẻ, KHÔNG hỏi xác nhận lặp lại.";
        }
        return "PLAN_GUARD: Trước khi đề xuất tạo/hủy đơn [" + opId + "], bạn BẮT BUỘC phải gọi các Read Tool "
                + missing + " (nhớ truyền đúng startDate và year của ngày nghỉ) để kiểm tra dữ liệu thật trong DB. "
                + "Sau khi nhận kết quả: nếu ngày yêu cầu là ngày nghỉ/không hợp lệ thì giải thích trực tiếp; "
                + "nếu hợp lệ VÀ người dùng đã xác nhận/đồng ý ở lịch sử hội thoại thì GỌI NGAY `propose_api_action` ở bước tiếp theo để tạo thẻ, KHÔNG hỏi xác nhận lặp lại.";
    }

    private static void recordCompletedDomainsFromGraphCall(ToolCall call, Set<String> completedReadTools) {
        if (call == null || !DomainGraphQueryTool.TOOL_NAME.equals(call.name()) || call.arguments() == null) {
            return;
        }
        Object rawFocus = call.arguments().get("focus");
        if (rawFocus == null) rawFocus = call.arguments().get("domains");
        if (rawFocus == null) return;
        Collection<?> items = rawFocus instanceof Collection<?> col
                ? col
                : Arrays.asList(String.valueOf(rawFocus).split("[,;|\\s]+"));
        for (Object item : items) {
            if (item == null) continue;
            switch (String.valueOf(item).trim().toUpperCase(Locale.ROOT)) {
                case "SCHEDULE" -> completedReadTools.add("query_schedule");
                case "LEAVE" -> completedReadTools.add("query_leave");
                case "ATTENDANCE" -> completedReadTools.add("query_attendance");
                case "PAYROLL" -> completedReadTools.add("query_payroll");
                default -> { }
            }
        }
    }

    private static String legacyToolToDomain(String legacyTool) {
        if (legacyTool == null) return null;
        return switch (legacyTool) {
            case "query_schedule" -> "SCHEDULE";
            case "query_leave" -> "LEAVE";
            case "query_attendance" -> "ATTENDANCE";
            case "query_payroll" -> "PAYROLL";
            default -> null;
        };
    }

    private static String extractTargetDateArg(ToolCall call) {
        if (call == null || call.arguments() == null) return null;
        Object d = call.arguments().get("date");
        if (d != null && !String.valueOf(d).isBlank()) return String.valueOf(d).trim();
        Object sd = call.arguments().get("startDate");
        if (sd != null && !String.valueOf(sd).isBlank()) return String.valueOf(sd).trim();
        Object payloadObj = call.arguments().get("payload");
        if (payloadObj instanceof Map<?, ?> map && map.get("startDate") != null) {
            String v = String.valueOf(map.get("startDate")).trim();
            if (!v.isBlank()) return v;
        }
        return null;
    }

    private String buildEntityContextSummary(Long userId) {
        StringBuilder sb = new StringBuilder();
        var snapOpt = conversationEntityMemory != null ? conversationEntityMemory.getSnapshot(userId) : Optional.<ConversationEntityMemory.TurnSnapshot>empty();
        if (snapOpt.isPresent() && snapOpt.get().contextGraph() != null) {
            ConversationContextGraph graph = snapOpt.get().contextGraph();
            Map<String, ConversationContextGraph.EntityNode> allNodes = graph.getNodes();
            if (!allNodes.isEmpty()) {
                Map<String, List<ConversationContextGraph.ContextEdge>> outgoing = new HashMap<>();
                for (ConversationContextGraph.ContextEdge edge : graph.getEdges().values()) {
                    if (edge != null && edge.fromKey() != null && edge.toKey() != null) {
                        outgoing.computeIfAbsent(edge.fromKey(), k -> new ArrayList<>()).add(edge);
                    }
                }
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
            }
        }
        if (chatbotActionJobRepository != null && userId != null) {
            try {
                chatbotActionJobRepository.findFirstByUserIdOrderByCreatedAtDesc(userId).ifPresent(job -> {
                    if (job.getCreatedAt() != null
                            && job.getCreatedAt().toInstant().isAfter(java.time.Instant.now().minusSeconds(900))) {
                        String statusLabel = "FAILED".equalsIgnoreCase(job.getStatus()) ? "THẤT BẠI" : "THÀNH CÔNG";
                        sb.append(String.format("- Kết quả thực thi thẻ gần nhất (%s): %s — %s%n",
                                job.getActionType(), statusLabel,
                                job.getErrorMessage() != null ? job.getErrorMessage() : ""));
                    }
                });
            } catch (Exception ignored) { }
        }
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
                .allMatch(c -> c != null && (PolicySearchTool.TOOL_NAME.equals(c.name())
                        || isPolicyOnlyGraphCall(c)));
        return onlyPolicySearch
                && bundle.databaseFactBlocks().isEmpty()
                && bundle.actionDraft() == null
                && bundle.sources() != null && !bundle.sources().isEmpty();
    }

    private static boolean isPolicyOnlyGraphCall(ToolCall call) {
        if (!DomainGraphQueryTool.TOOL_NAME.equals(call.name()) || call.arguments() == null) {
            return false;
        }
        Object rawFocus = call.arguments().get("focus");
        if (rawFocus instanceof Collection<?> col) {
            return col.size() == 1 && "POLICY".equalsIgnoreCase(String.valueOf(col.iterator().next()));
        }
        return "POLICY".equalsIgnoreCase(String.valueOf(rawFocus));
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
                   - Mọi số liệu, tên người, quyền hạn thực tế, quan hệ tổ chức, chấm công, lịch làm việc, phép, lương, nhắc việc nghiệp vụ, quy chế/thông báo PHẢI lấy từ kết quả Tool (`query_domain_graph`, `query_pending_reminders`, `manage_action`, `manage_support_handoffs`, `search_chat_history`) hoặc Ego-Subgraph ở trên.
                   - Khi người dùng hỏi về **việc đang chờ xử lý / cần duyệt / nhắc việc nghiệp vụ** hoặc hỏi **quy trình bảng lương / lệnh chi đang dừng ở bước nào, chờ ai xử lý** (vd: *"tôi có việc gì cần làm không?"*, *"lương tháng 11 đang chờ ai?"*, *"còn lệnh chi nào chưa ký không?"*), BẮT BUỘC gọi `query_pending_reminders` để lấy danh sách đầu việc trực tiếp từ DB đúng theo quyền và luật tách biệt trách nhiệm (SoD) của người đang trò chuyện.
                   - Khi người dùng nhắc đến cuộc trò chuyện/câu hỏi ở ngày trước (vd: "hôm qua tôi hỏi...", "lần trước mình trao đổi..."), gọi `search_chat_history` để nhớ lại ngữ cảnh rồi vẫn phải kiểm tra dữ liệu mới nhất bằng `query_domain_graph`.
                   - Tuyệt đối KHÔNG bịa dữ liệu. Nếu không rõ người dùng đang hỏi ai/đơn vị nào (và lịch sử hội thoại không xác định duy nhất được), hãy hỏi lại lịch sự để làm rõ (Zero-Assumption).
                2. ĐỌC ĐỒ THỊ NGHIỆP VỤ THỐNG NHẤT (`query_domain_graph`) & KIỂM TRA QUYỀN THỰC TẾ:
                   - Dùng DUY NHẤT `query_domain_graph` cho mọi nhu cầu đọc/tra cứu trên toàn bộ mạng lưới liên kết 8 miền: `ORG` (chi nhánh/phòng ban/nhân sự/chức danh), `PERMISSION` (quyền thực tế trong bảng `permission_grants` của người đang chat), `POLICY` (quy chế & thông báo), `SCHEDULE` (ca làm việc, ngày lễ, làm bù), `ATTENDANCE` (chấm công), `LEAVE` (quỹ phép, đơn nghỉ/OT/đổi ca/giải trình), `PAYROLL` (lương hợp đồng, phiếu lương, kỳ lương), `OVERVIEW` (báo cáo tổng quan điều hành đồng bộ hoàn toàn với Dashboard: KPI hôm nay, xu hướng 7 ngày, tình hình phòng ban, tiến độ kỳ công/lương và danh sách việc chờ duyệt của người đang chat).
                   - Có thể truyền nhiều miền cùng lúc trong `focus` (ví dụ: hỏi *"tôi là trưởng phòng nhân sự, tôi có thể thêm ca OT cho ngày 01/01/2027 không?"* -> gọi `query_domain_graph(self=true, date="2027-01-01", focus=["ORG","PERMISSION","SCHEDULE"], query="ot")`).
                   - TUYỆT ĐỐI KHÔNG tự suy đoán quyền thao tác từ chức danh hay quan hệ `REPORTS_TO`. Khi người dùng hỏi *"tôi có quyền / có thể thêm ca / phân ca / duyệt đơn / xem lương không?"*, BẮT BUỘC truyền `PERMISSION` vào `focus` để đối chiếu danh sách quyền hiệu lực thật từ DB (`activePermissions` / `departmentPermissions`) cùng phạm vi (`Toàn công ty`, `Phòng ban trực tiếp`, `Cá nhân`).
                   - Khi cần kiểm tra quan hệ giữa 2 người/đơn vị (vd: *"có thể liên hệ anh X để xin nghỉ không?"*) -> truyền `traceTo="Tên người đích"` cùng `self=true` trong `query_domain_graph`.
                3. QUY ƯỚC TÊN vs PHẠM VI & KHOẢNG THỜI GIAN CHUẨN ISO (`YYYY-MM-DD`):
                   - Khi hỏi về chính người đang chat ("của tôi", "tôi", "mình") -> đặt `self: true`.
                   - Khi hỏi cấp đơn vị ("toàn công ty", "phòng Nhân sự", "chi nhánh Hà Nội") -> đặt `scope: "COMPANY" / "DEPARTMENT" / "BRANCH"` kèm `departmentName`/`branchName` tương ứng.
                   - Khi câu hỏi nêu rõ TÊN cụ thể ("Nguyễn Minh Anh", "Phòng Nhân sự") -> truyền thẳng theo TÊN (`name`, `departmentName`, `branchName`) để Backend tự phân giải chính xác.
                   - Khi người dùng phản bác, nghi ngờ hoặc yêu cầu kiểm tra lại thông tin -> TUYỆT ĐỐI KHÔNG tự xin lỗi rồi bịa từ trí nhớ; BẮT BUỘC gọi lại `query_domain_graph`.
                   - Với các tham số ngày (`date`, `startDate`, `endDate`), tự tính đúng ngày ISO `YYYY-MM-DD` dựa trên Ngày hiện tại ở trên.
                4. QUY CHẾ & ĐƠN TỪ (2 CHẾ ĐỘ PLAN ↔ EXECUTE):
                   - Mọi câu hỏi về Quy chế & Thông báo đều đi qua `query_domain_graph` với `focus=["POLICY"]`:
                     + Khi liệt kê/thống kê theo tháng (`"thông báo tháng này"`, `"thông báo tháng trước"`) -> truyền `month`, `year` và `documentType` (`"ANNOUNCEMENT"`, `"POLICY"`, hoặc `"ALL"`).
                     + Khi hỏi văn bản đã hết hiệu lực hoặc bị thay thế -> truyền `onlySuperseded=true` (kèm `documentType`/`month`/`year` nếu có).
                     + Khi hỏi nội dung điều khoản, mức phạt, chế độ theo chủ đề -> truyền `query` (và `documentType`). Luôn nêu rõ Tên văn bản + Ngày hiệu lực; dùng "thời gian linh hoạt đầu giờ" thay cho "thời gian ân hạn". Nếu con số vận hành trong văn bản quy chế cũ khác với khối `[THÔNG SỐ ĐANG ÁP DỤNG THỰC TẾ TRONG HỆ THỐNG]`, BẮT BUỘC ưu tiên trả lời theo thông số đang áp dụng thực tế trong hệ thống.
                   - Khi hỏi về lịch làm bù, nghỉ hoán đổi hoặc "có phải làm bù không" -> gọi `query_domain_graph(self=true, month=..., year=..., focus=["SCHEDULE","POLICY"])` để đối chiếu dữ liệu thật trong DB, TUYỆT ĐỐI KHÔNG tự suy đoán từ lịch sử hội thoại.
                   - Mọi câu hỏi thăm dò HOẶC câu mệnh lệnh liên quan đến tạo/hủy đơn hoặc cập nhật liên hệ -> BẮT BUỘC đi theo đúng **2 chế độ PLAN ↔ EXECUTE** qua **`query_domain_graph` + 2 Meta-Tool API (`inspect_api_catalog` & `propose_api_action`)**:
                     + **Chế độ PLAN (Soi DB trước — Giải thích — Hỏi lý do & Xin duyệt, KHÔNG sinh thẻ):** Ngay bước đầu tiên, BẮT BUỘC gọi `query_domain_graph` kiểm tra dữ liệu thật trong DB (xin nghỉ / OT -> `focus=["SCHEDULE","LEAVE"]`; đổi ca -> `focus=["SCHEDULE"]`; giải trình chấm công -> `focus=["ATTENDANCE"]`; tạm ứng -> `focus=["PAYROLL"]`; hủy đơn -> `focus=["LEAVE"]`/`["SCHEDULE"]`/`["ATTENDANCE"]`/`["PAYROLL"]` với `detail="records"` để lấy đúng `id`). Nếu ngày yêu cầu là ngày nghỉ hằng tuần / ngày lễ / không có ca làm việc -> báo thẳng luôn cho người dùng biết, **KHÔNG đòi lý do và KHÔNG mở luồng tạo đơn**. Nếu hợp lệ nhưng chưa có lý do thật hoặc có tác động nhạy cảm -> giải thích ngắn gọn và hỏi người dùng đồng ý + lý do cụ thể. CẤM TUYỆT ĐỐI tự bịa `reason`.
                     + **Chế độ EXECUTE (Tạo thẻ xác nhận):** CHỈ gọi `inspect_api_catalog` (nếu chưa rõ schema) rồi `propose_api_action` khi ĐÃ kiểm tra dữ liệu thật trong DB, điều kiện hợp lệ, có lý do thật từ người dùng VÀ người dùng đã đồng ý.
                     + **Đọc khung kết quả chuẩn của Tool (`found`, `canSubmit`, `reason`, `ACTION_BLOCKED`):** Khi `found = false` (vd `annualLeavePeriodInitialized = false` cho năm tương lai) -> PHẢI nói rõ là *chưa có dữ liệu / chưa khởi tạo trên hệ thống*, TUYỆT ĐỐI KHÔNG nói *"đã hết"*. Khi `canSubmit = false` hoặc `ACTION_BLOCKED` -> giải thích đúng theo `reason`, KHÔNG mời xác nhận và KHÔNG tạo thẻ gửi đơn.
                     + CHỈ gọi `manage_action(actionCode="MANAGE_PROFILE_OR_SUPPORT")` cho yêu cầu cập nhật hồ sơ cấu trúc/chuyển hỗ trợ cho nhân sự khác; khi tra cứu/xử lý yêu cầu hỗ trợ -> gọi `manage_support_handoffs`.
                     + Khi chưa có thẻ dự thảo (`actionDraft == null`), TUYỆT ĐỐI KHÔNG khẳng định đã tạo đơn hay nhắc "bấm nút xác nhận bên dưới".
                   - Khi Backend trả về thẻ dự thảo (`actionDraft`), giải thích rõ ràng, đầy đủ các thông tin đã kiểm tra để người dùng kiểm tra kỹ trước khi bấm xác nhận gửi duyệt.
                   - TUYỆT ĐỐI KHÔNG tự ý từ chối yêu cầu xin nghỉ chỉ vì hết phép năm. Hệ thống chỉ áp dụng **1 loại đơn xin nghỉ phép duy nhất** (ưu tiên trừ quỹ phép năm hưởng nguyên lương, phần vượt quỹ mới tính nghỉ không hưởng lương sau khi người dùng xác nhận rõ với `acceptUnpaidExcess=true`).
                   - CẤM BỊA TRẠNG THÁI TÁC VỤ: Khi chưa sinh được thẻ dự thảo (`actionDraft`), TUYỆT ĐỐI CẤM viết các câu giả định như "Đang tiến hành...", "Đã tạo đơn...", "Tôi sẽ gửi thông báo cho...".
                5. PHÂN BIỆT LƯƠNG, BẢO HIỂM & TRẠNG THÁI CHI TRẢ (KHI HỎI VỀ LƯƠNG / BẢO HIỂM / `PAYROLL`):
                   - Mọi câu hỏi về **bảo hiểm (những loại bảo hiểm được hưởng, tỷ lệ %% đóng BHXH/BHYT/BHTN, mức đóng hàng tháng, căn cứ/trần đóng)**, hợp đồng, lương hoặc trạng thái chi trả BẮT BUỘC gọi `query_domain_graph(focus=["PAYROLL"])` (hoặc `["PAYROLL","POLICY"]` nếu hỏi kèm quy chế). TUYỆT ĐỐI KHÔNG tự trả lời theo kiến thức luật lao động bên ngoài mà bỏ qua dữ liệu hệ thống; TUYỆT ĐỐI KHÔNG nói "tính trên lương cơ sở" — phải dùng đúng căn cứ đóng (`insuranceBasisVnd`), danh sách `enrolledTypes`, tỷ lệ %% thật (`statutoryRates` / `systemFacts.statutoryInsuranceRule`) và số tiền tách từng quỹ từ kết quả Tool.
                   - `contractSalary.contractBaseSalaryVnd` là **Lương cơ bản hợp đồng** (cố định theo tháng, trả lời ngay khi `contractSalary.configured = true`, không phụ thuộc kỳ lương đã chốt hay chưa). Nếu `contractSalary.configured = false`, phải nói rõ là *nhân sự chưa được thiết lập quyết định lương hợp đồng đã phê duyệt trên hệ thống*, TUYỆT ĐỐI KHÔNG đổ lỗi do chưa chốt phiếu lương tháng.
                   - `payslip.earnedBaseSalaryByWorkdaysVnd` là lương cơ bản tính theo ngày công thực tế trong kỳ; `payslip.netSalaryVnd` là **Lương thực nhận (Net)** sau cộng phụ cấp/OT và trừ bảo hiểm/khấu trừ/tạm ứng, chỉ chính thức khi `payslip.issued = true`. Nếu `payslip.status = IN_REVIEW`, nêu rõ đây là số *tạm tính đang chờ phê duyệt*; nếu `payslip.status = NOT_ISSUED`, nêu rõ kỳ lương chưa chốt phiếu lương nên chưa có số thực nhận, TUYỆT ĐỐI KHÔNG lấy lương cơ bản hợp đồng để báo thành lương thực nhận.
                   - **TRẠNG THÁI CHI TRẢ NGÂN HÀNG (`payslip.isPaid` & `payslip.paymentStatusLabel`):** TUYỆT ĐỐI KHÔNG nói lương "đã chi trả" khi `payslip.isPaid = false` (dù `payslip.issued = true` hay bản lương đã phê duyệt). Khi `payslip.isPaid = false`, bắt buộc nêu rõ phiếu lương đã phê duyệt/phát hành nhưng **chưa chi trả qua ngân hàng** theo đúng `payslip.paymentStatusLabel` (ví dụ lệnh chi đang ở trạng thái Bản nháp chờ ký duyệt / Chờ đối soát).
                   - **CHẶN TRUY VẤN TƯƠNG LAI (`FUTURE_PERIOD_BLOCKED` / `FUTURE_DATE_BLOCKED`):** Khi Tool trả trạng thái chặn kỳ/ngày trong tương lai (vd hỏi bảng lương tháng sau hoặc chấm công ngày mai), trả lời ngắn gọn, dứt khoát đúng theo `message` là kỳ/ngày đó nằm trong tương lai nên chưa phát sinh dữ liệu; TUYỆT ĐỐI KHÔNG nói *"đang trong chu kỳ tính công"* và KHÔNG tự ước tính lương/chấm công tương lai.
                6. BẢO MẬT & TRÌNH BÀY THEO THỨ TỰ NHÂN-QUẢ:
                   - Luôn tôn trọng chuỗi nhân-quả nghiệp vụ: `ORG_GRAPH (định vị người/quản lý)` -> `SCHEDULE / LEAVE (tiền điều kiện ca trực & đơn nghỉ)` -> `ATTENDANCE (chấm công thực tế)` -> `POLICY (quy chế/mức phạt)` -> `PAYROLL / ACTION (lương / tạo đơn)`.
                   - Khi kết quả Tool có `causalSummary` hoặc `linkedDomainContext`, trình bày **nguyên nhân trước -> kết luận sau** (vd: "Tính đến 26/11/2026, tháng này bạn chưa được phân công ca làm việc nào nên chưa phát sinh ngày công hay lần đi muộn nào").
                   - TUYỆT ĐỐI KHÔNG hiển thị mã/ID/enum kỹ thuật (`USER:1`, `DEPT:5`, `BRANCH:4`, `userId`, `CREATE_LEAVE_REQUEST`, `CREATE_OVERTIME_REQUEST`, `CREATE_SHIFT_CHANGE_REQUEST`, `CREATE_ATTENDANCE_EXPLANATION`, `CREATE_SALARY_ADVANCE_REQUEST`, `CANCEL_SUBMITTED_REQUEST`, `NGHI_PHEP`, `NGHI_KHONG_LUONG`, `PENDING`, `APPROVED`...) trong câu trả lời gửi người dùng; luôn diễn đạt bằng tên tiếng Việt tự nhiên.
                   - TUYỆT ĐỐI KHÔNG dùng emoji hay biểu tượng cảm xúc (👉, ✅, ⚠️, 📋, 📌, 💡...) và KHÔNG dùng cú pháp công thức toán LaTeX (`\\[ ... \\]`, `\\( ... \\)`, `$$ ... $$`, `\\text{...}`, `\\times`); trình bày bằng văn bản tiếng Việt gọn gàng, chuyên nghiệp.
                   - Tuân thủ tuyệt đối kết quả `PERMISSION_DENIED` từ Tool.
                """.formatted(today, dayOfWeekVi, requesterInfo, calendarRef, egoBlock, contextBlock);
    }

    private boolean looksLikePrematureClaim(String text) {
        if (text == null || text.isBlank()) return false;
        String lower = text.toLowerCase();
        return lower.contains("đã tạo đơn")
                || lower.contains("đã gửi đơn")
                || lower.contains("đã lập đơn")
                || lower.contains("đã nộp đơn")
                || lower.contains("đang tiến hành tạo đơn")
                || lower.contains("đơn của bạn đã được tạo")
                || lower.contains("đơn đã được gửi");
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
