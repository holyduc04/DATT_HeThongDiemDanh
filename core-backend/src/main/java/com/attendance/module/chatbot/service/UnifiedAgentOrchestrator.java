package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationContextGraph;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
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
            List<ChatTurnItem> recent = conversationEntityMemory.getRecentTurns(currentUser.getId());
            int start = Math.max(0, recent.size() - MAX_HISTORY_TURNS);
            for (int i = start; i < recent.size(); i++) {
                ChatTurnItem t = recent.get(i);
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
                boolean cacheable = isPublicPolicyCacheable(allExecutedCalls, bundle);
                if (turn.text() != null && !turn.text().isBlank()) {
                    return AgentLoopOutcome.success(ChatResponse.builder()
                            .reply(turn.text())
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
        if (invokedAnyTool && lastToolSummary != null && !lastToolSummary.isBlank()) {
            return AgentLoopOutcome.success(ChatResponse.builder()
                    .reply(lastToolSummary)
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
        if (graph.getNodes().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        graph.getNodes().values().stream()
                .filter(n -> n != null && n.ref() != null && n.ref().id() != null)
                .sorted(Comparator.comparingInt(ConversationContextGraph.EntityNode::lastTurnIndex).reversed())
                .limit(12)
                .forEach(n -> sb.append(String.format("- %s(id=%d): %s\n",
                        n.ref().type(), n.ref().id(), n.ref().displayName())));
        return sb.toString().trim();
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
        String requesterInfo = currentUser != null
                ? String.format("Người đang trò chuyện: %s (userId=%d).",
                        currentUser.getFullName() != null ? currentUser.getFullName() : currentUser.getEmail(),
                        currentUser.getId())
                : "";
        String contextBlock = (entityContextSummary != null && !entityContextSummary.isBlank())
                ? "\nCÁC THỰC THỂ ĐÃ XUẤT HIỆN TRONG CUỘC TRÒ CHUYỆN (dùng đúng id khi người dùng nói 'phòng này', 'em ấy', 'trong số này', 'ở trên'):\n" + entityContextSummary
                : "";

        return """
                Bạn là Trợ lý AI Chấm công & Nhân sự nội bộ hoạt động theo vòng lặp ReAct (Think -> Act -> Observe -> Answer).
                Trả lời bằng tiếng Việt ngắn gọn, rõ ràng, tự nhiên, chính xác tuyệt đối.
                Ngày hiện tại: %s. %s%s

                NGUYÊN TẮC BẮT BUỘC:
                1. TRUNG THỰC GROUND TRUTH (ZERO-HALLUCINATION):
                   - Mọi số liệu, tên người, địa chỉ, lịch làm việc, quy chế PHẢI lấy từ kết quả Tool (`query_entity`, `search_policy`, `manage_action`).
                   - Tuyệt đối KHÔNG bịa dữ liệu. Nếu không rõ người dùng đang hỏi ai/đơn vị nào (và lịch sử hội thoại không xác định duy nhất được), hãy hỏi lại lịch sự để làm rõ (Zero-Assumption).
                2. VÒNG LẶP REACT ĐA BƯỚC THEO KHÓA NGOẠI `id`:
                   - `query_entity` luôn trả về JSON kèm khóa ngoại (`id`, `branchId`, `departmentId`, `managerId`, `lineManagerId`, `branchManagerId`).
                   - Nếu câu hỏi cần thông tin ở thực thể liên kết (vd: hỏi địa chỉ của Phòng Nhân sự -> bước 1 gọi `query_entity(DEPARTMENT, filter={name:"Phòng Nhân sự"})` nhận `branchId` -> bước 2 gọi tiếp `query_entity(BRANCH, id=branchId)` để lấy `address`), HÃY TỰ GỌI TIẾP BƯỚC 2, 3 cho đến khi đủ dữ kiện mới trả lời!
                   - Nếu bước 1 đã đủ thông tin (vd: hỏi thông tin Phòng Nhân sự), trả lời ngay, không gọi thừa.
                3. MỌI THAM CHIẾU ĐỀU QUY VỀ `id`:
                   - Khi hỏi về chính người đang chat ("của tôi", "tôi", "mình") -> đặt `self: true`.
                   - Khi hỏi về người thứ 3 ("anh ấy", "chị ấy", "em ấy", "phòng này", "phòng ở trên") -> đối chiếu lịch sử hội thoại và bảng thực thể ở trên để truyền đúng `id` (tuyệt đối không nhầm "em ấy" thành `self: true`).
                4. QUY CHẾ & ĐƠN TỪ:
                   - Mọi câu hỏi về quy chế, nội quy, mức phạt, chế độ, tình huống đi muộn/nghỉ phép -> BẮT BUỘC gọi `search_policy` và nêu rõ Tên văn bản + Ngày hiệu lực; dùng "thời gian linh hoạt đầu giờ" thay cho "thời gian ân hạn".
                   - Mọi yêu cầu tạo/xác nhận/hủy đơn -> gọi `manage_action`. Nếu loại đơn không có trong enum hỗ trợ, trả lời rõ hệ thống chưa hỗ trợ.
                5. BẢO MẬT & TRÌNH BÀY:
                   - Không tự hiển thị mã/ID kỹ thuật (`userId`, `departmentId`, `branchId`) trong câu trả lời gửi người dùng (ID chỉ dùng nội bộ để gọi tool).
                   - Tuân thủ tuyệt đối kết quả `PERMISSION_DENIED` từ Tool.
                """.formatted(today, requesterInfo, contextBlock);
    }
}
