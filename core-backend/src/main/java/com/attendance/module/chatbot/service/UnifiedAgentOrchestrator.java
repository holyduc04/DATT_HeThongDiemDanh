package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.learning.ChatbotTurnCompletedEvent;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.service.client.*;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Bộ điều phối Online Unified Loop (Tool Calling) — hợp nhất Query, Policy RAG và Action thành 1 vòng lặp duy nhất.
 * Mọi Tool đều fill dữ kiện vào cùng {@link CanonicalTurnBundle} như luồng Offline;
 * hỗ trợ chạy Tool song song (Virtual Threads), Speculative Prefetch và phát event tự học {@code @Async}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnifiedAgentOrchestrator {

    private static final int MAX_STEPS = 5;

    private final ChatbotToolRegistry toolRegistry;

    @Autowired(required = false)
    private ChatModelClientFactory chatModelClientFactory;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    // [PERF] Virtual Threads executor cho chạy Tool song song & Speculative Prefetch
    @Autowired(required = false)
    @Qualifier("chatbotParallelExecutor")
    private Executor parallelExecutor;

    // [PERF] Hỗ trợ Speculative Prefetch Policy RAG trong lúc chờ LLM bước 1
    @Autowired(required = false)
    private PolicyEmbeddingService policyEmbeddingService;

    // [SELF_LEARNING] Phát event sau khi trả kết quả để học nền @Async (0ms block user)
    @Autowired(required = false)
    private ApplicationEventPublisher eventPublisher;

    private ChatModelClient overrideChatClient;

    public void setOverrideChatClient(ChatModelClient client) {
        this.overrideChatClient = client;
    }

    public boolean isModelAvailable() {
        ChatModelClient client = resolveClient();
        return client != null && client.isAvailable() && toolRegistry != null;
    }

    private ChatModelClient resolveClient() {
        return overrideChatClient != null
                ? overrideChatClient
                : (chatModelClientFactory != null ? chatModelClientFactory.getClient() : null);
    }

    public Optional<ChatResponse> runLoop(
            String userMessage,
            User currentUser,
            Set<Long> authorizedPolicyIds,
            String contactAdvice) {
        ChatModelClient client = resolveClient();
        if (client == null || !client.isAvailable() || toolRegistry == null) {
            return Optional.empty();
        }

        List<ToolSpec> toolSpecs = toolRegistry.getSpecsForUser(currentUser);
        if (toolSpecs.isEmpty()) {
            return Optional.empty();
        }

        LocalDate today = LocalDate.now();
        ToolExecutionContext toolCtx = new ToolExecutionContext(currentUser, today, authorizedPolicyIds, contactAdvice);

        List<AgentMessage> messages = new ArrayList<>();
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            List<ChatTurnItem> recent = conversationEntityMemory.getRecentTurns(currentUser.getId());
            int start = Math.max(0, recent.size() - 4);
            for (int i = start; i < recent.size(); i++) {
                ChatTurnItem t = recent.get(i);
                if (t.userMessage() != null && !t.userMessage().isBlank()) {
                    messages.add(AgentMessage.user(t.userMessage()));
                }
                if (t.botReply() != null && !t.botReply().isBlank()) {
                    messages.add(AgentMessage.assistantText(t.botReply()));
                }
            }
        }
        messages.add(AgentMessage.user(userMessage));

        String systemInstruction = buildAgentSystemInstruction(today);
        String lastToolSummary = null;
        boolean invokedAnyTool = false;
        List<ToolCall> allExecutedCalls = new ArrayList<>();

        // [PERF - SPECULATIVE PREFETCH] Trong lúc chờ LLM bước 1, bắn song song tìm sẵn Policy RAG trong RAM
        if (policyEmbeddingService != null && parallelExecutor != null
                && authorizedPolicyIds != null && !authorizedPolicyIds.isEmpty()
                && userMessage != null && userMessage.matches("(?iu).*(?:quy chế|quy định|nội quy|phạt|chế độ|phúc lợi|chính sách|điều khoản).*")) {
            String prefetchQuery = userMessage.trim();
            CompletableFuture<List<PolicyEmbeddingService.ScoredChunk>> prefetchFuture =
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            return policyEmbeddingService.searchRelevantChunks(prefetchQuery, authorizedPolicyIds, 3, 0.55);
                        } catch (Exception e) {
                            return null;
                        }
                    }, parallelExecutor);
            toolCtx.attachSpeculativePolicyPrefetch(prefetchQuery, prefetchFuture);
        }

        for (int step = 0; step < MAX_STEPS; step++) {
            ModelTurnResult turn;
            try {
                turn = client.generateWithTools(systemInstruction, messages, toolSpecs);
            } catch (Exception e) {
                log.warn("[UNIFIED_TOOL_CALL] Lỗi gọi model ở step {}: {}", step, e.getMessage());
                break;
            }
            if (turn == null) {
                break;
            }
            if (!turn.hasToolCalls()) {
                CanonicalTurnBundle bundle = toolCtx.toCanonicalTurnBundle();
                if (!invokedAnyTool && !bundle.hasDataOrPolicyOrAction()) {
                    log.info("[UNIFIED_TOOL_CALL] Model không gọi Tool nào ở step {}, chuyển fallback về lõi Offline chuẩn.", step);
                    return Optional.empty();
                }
                if (turn.text() != null && !turn.text().isBlank()) {
                    // [SELF_LEARNING] Phát event bất đồng bộ để học Tool-Recipe + Response-Pattern ở nền
                    publishLearningEvent(currentUser, userMessage, bundle, turn.text(), allExecutedCalls);
                    return Optional.of(ChatResponse.builder()
                            .reply(turn.text())
                            .fallback(false)
                            .sources(bundle.sources())
                            .actionDraft(bundle.actionDraft())
                            .contactAdvice(contactAdvice)
                            .build());
                }
                if (bundle.hasDataOrPolicyOrAction() && bundle.canonicalReply() != null) {
                    return Optional.of(bundle.toChatResponse(false));
                }
                break;
            }

            invokedAnyTool = true;
            List<ToolCall> calls = turn.toolCalls();
            allExecutedCalls.addAll(calls);
            messages.add(AgentMessage.assistantToolCalls(calls));

            // [PERF - PARALLEL TOOL CALLS] Nếu Model gọi >= 2 tool cùng lúc -> chạy song song bằng Virtual Threads,
            // gắn chính xác orderIndex (0..N-1) để ghép Multi-Block đúng thứ tự câu hỏi gốc của user.
            List<String> results;
            if (calls.size() > 1 && parallelExecutor != null) {
                List<CompletableFuture<String>> futures = new ArrayList<>(calls.size());
                for (int idx = 0; idx < calls.size(); idx++) {
                    final ToolCall call = calls.get(idx);
                    final int orderIdx = idx;
                    futures.add(CompletableFuture.supplyAsync(() -> {
                        toolCtx.beginCall(call.id(), orderIdx);
                        try {
                            return toolRegistry.execute(call.name(), toolCtx, call.arguments());
                        } finally {
                            toolCtx.endCall();
                        }
                    }, parallelExecutor));
                }
                results = futures.stream().map(CompletableFuture::join).toList();
            } else {
                results = new ArrayList<>(calls.size());
                for (int idx = 0; idx < calls.size(); idx++) {
                    ToolCall call = calls.get(idx);
                    toolCtx.beginCall(call.id(), idx);
                    try {
                        results.add(toolRegistry.execute(call.name(), toolCtx, call.arguments()));
                    } finally {
                        toolCtx.endCall();
                    }
                }
            }

            for (int i = 0; i < calls.size(); i++) {
                ToolCall call = calls.get(i);
                String result = results.get(i);
                lastToolSummary = result;
                log.debug("[UNIFIED_TOOL_CALL] step={} tool={} -> {}", step, call.name(),
                        result != null && result.length() > 160 ? result.substring(0, 160) + "..." : result);
                messages.add(AgentMessage.toolResult(call.id(), call.name(), result));
            }

            // [SINGLE-PASS MULTI-BLOCK SHORT-CIRCUIT] Nếu ở step 0 chỉ tra cứu DB (1 hoặc nhiều block song song)
            // và mọi block đều đã được phân loại & render (có responseTemplate hoặc bị chặn quyền/nhập nhằng an toàn) ->
            // ghép nối đúng thứ tự gốc, cắt outro trung gian và trả ngay trong 1 lượt LLM duy nhất!
            boolean allStructuredQueries = !calls.isEmpty() && calls.stream()
                    .allMatch(c -> com.attendance.module.chatbot.engine.tool.StructuredQueryTool.TOOL_NAME.equals(c.name()));
            if (step == 0 && allStructuredQueries && toolCtx.hasRenderedBlocksForAllCalls(calls.size())) {
                List<com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.RenderedBlock> orderedBlocks =
                        toolCtx.getOrderedRenderedBlocks();
                var assembledOpt = new com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer()
                        .assembleBlocks(orderedBlocks);
                if (assembledOpt.isPresent()) {
                    CanonicalTurnBundle bundle = toolCtx.toCanonicalTurnBundle();
                    String assembledReply = assembledOpt.get();
                    var firstLearnBlock = orderedBlocks.stream()
                            .filter(b -> !b.outcome().isSafetyBypass() && b.templateSpec() != null)
                            .findFirst()
                            .orElse(null);
                    log.info("[UNIFIED_TOOL_CALL] Single-Pass Multi-Block thành công ở step 0 ({} block, 1 lượt LLM duy nhất).",
                            orderedBlocks.size());
                    publishLearningEvent(
                            currentUser, userMessage, bundle, assembledReply, allExecutedCalls,
                            firstLearnBlock != null ? firstLearnBlock.templateSpec() : null,
                            firstLearnBlock != null ? firstLearnBlock.entityType() : null,
                            firstLearnBlock != null ? firstLearnBlock.outcome().toRenderOutcome() : com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.RenderOutcome.BYPASSED_SAFETY,
                            orderedBlocks
                    );
                    return Optional.of(ChatResponse.builder()
                            .reply(assembledReply)
                            .fallback(false)
                            .sources(bundle.sources())
                            .actionDraft(bundle.actionDraft())
                            .contactAdvice(contactAdvice)
                            .build());
                }
            }
        }

        CanonicalTurnBundle fallbackBundle = toolCtx.toCanonicalTurnBundle();
        if (fallbackBundle.hasDataOrPolicyOrAction() && fallbackBundle.canonicalReply() != null) {
            return Optional.of(fallbackBundle.toChatResponse(false));
        }
        if (invokedAnyTool && lastToolSummary != null && !lastToolSummary.isBlank()) {
            return Optional.of(ChatResponse.builder()
                    .reply(lastToolSummary)
                    .fallback(false)
                    .sources(fallbackBundle.sources())
                    .actionDraft(fallbackBundle.actionDraft())
                    .contactAdvice(contactAdvice)
                    .build());
        }
        return Optional.empty();
    }

    private void publishLearningEvent(
            User currentUser,
            String userMessage,
            CanonicalTurnBundle bundle,
            String finalReply,
            List<ToolCall> executedCalls) {
        publishLearningEvent(currentUser, userMessage, bundle, finalReply, executedCalls, null, null, null, List.of());
    }

    private void publishLearningEvent(
            User currentUser,
            String userMessage,
            CanonicalTurnBundle bundle,
            String finalReply,
            List<ToolCall> executedCalls,
            com.attendance.module.chatbot.engine.learning.ResponseTemplateSpec templateSpec,
            String templateEntity,
            com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.RenderOutcome templateOutcome,
            List<com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.RenderedBlock> renderedBlocks) {
        if (eventPublisher == null || bundle == null || !bundle.hasDataOrPolicyOrAction()) {
            return;
        }
        try {
            Long uid = currentUser != null ? currentUser.getId() : null;
            eventPublisher.publishEvent(new ChatbotTurnCompletedEvent(
                    uid, userMessage, bundle, finalReply, executedCalls, true, null, null,
                    templateSpec, templateEntity, templateOutcome, renderedBlocks));
        } catch (Exception ignored) {
        }
    }

    private String buildAgentSystemInstruction(LocalDate today) {
        return """
                Bạn là Trợ lý AI Chấm công & Nhân sự nội bộ. Trả lời bằng tiếng Việt ngắn gọn, chính xác, tự nhiên.
                Ngày hiện tại: %s.
                NGUYÊN TẮC BẮT BUỘC:
                1. DỮ KIỆN GỐC & SUY LUẬN ÁP DỤNG (3 TẦNG — MỌI MIỀN NGHIỆP VỤ):
                   - Tầng 1 (Ground Truth): Chỉ khẳng định số liệu, lịch làm việc, quy định lấy từ Tool/ngữ cảnh thật; tuyệt đối không bịa thêm số liệu hay quy định không tồn tại.
                   - Tầng 2 (Applied Reasoning): Với mọi câu hỏi tình huống/giả định (độc lập hoặc nối tiếp), ĐƯỢC PHÉP suy luận áp dụng trực tiếp logic từ dữ kiện/quy chế đã có và các nghiệp vụ hệ thống hỗ trợ để giải thích hệ quả thực tế, không từ chối máy móc khi căn cứ hiện có đã suy ra được.
                   - Tầng 3 (Minh bạch ranh giới): Tách rõ phần đã có căn cứ (trích nguồn/số liệu) với phần mở rộng chưa có quy định chi tiết, đồng thời gợi mở bước xử lý khả thi (tạo đơn phù hợp hoặc liên hệ quản lý/HR).
                2. Nhiệm vụ của bạn là căn chỉnh văn phong câu trả lời thật tự nhiên, bám sát ĐẦY ĐỦ 100%% các sự thật, con số và trích dẫn đã được Tool trả về (không lược bỏ bất kỳ vế nào).
                3. Nếu câu hỏi chứa thông tin/con số/giả định (vd: mức phạt, lương, ngày làm), hãy gọi Tool thích hợp (có thể gọi nhiều Tool cùng lúc) để kiểm chứng và đính chính rõ nếu sai lệch với Ground Truth.
                4. Với quy chế/chính sách: nêu rõ Tên văn bản và Ngày hiệu lực từ kết quả search_policy; dùng "thời gian linh hoạt đầu giờ" thay cho "thời gian ân hạn".
                5. Với yêu cầu tạo đơn không có trong danh sách hỗ trợ của manage_action: trả lời rõ hệ thống hiện chưa hỗ trợ, tuyệt đối không ép sang loại đơn khác.
                6. Không hiển thị Mã nhân viên / ID cạnh tên; tuân thủ kết quả phân quyền từ Core Tool.
                7. Kể cả khi tên/email của một người, phòng ban hoặc chi nhánh đã xuất hiện ở lượt hội thoại trước, khi người dùng hỏi tiếp thông tin/liên hệ/chi tiết về thực thể đó (vd: "người này", "anh/chị này", "phòng đó"), BẮT BUỘC vẫn phải gọi Tool `execute_structured_query` (truyền rõ `entity`, `origin`, `targetName`, `aspects`) để lấy đầy đủ dữ liệu chuẩn từ CSDL thay vì trả lời chay từ lịch sử chat.
                8. Khi gọi `execute_structured_query`, BẮT BUỘC truyền kèm `responseTemplate` gồm đủ `hasDataTemplate` (`intro`, `clauses` theo từng `Entity.aspect`, `outro`) và `noDataTemplate` (`emptyText`, `suggestion`) dùng placeholder `{{Entity.aspect}}` / `{{TARGET_NAME}}` / `{{TIME_WINDOW}}` để hệ thống tự điền dữ kiện thật sau RBAC và phản hồi ngay trong 1 lượt.
                9. GIỌNG ĐIỆU & KỶ LUẬT SUY LUẬN (MỌI MIỀN NGHIỆP VỤ): Luôn trả lời lịch sự, mang tính hỗ trợ; hiển thị số gọn gàng (bỏ `.0` thừa với số nguyên). Tuyệt đối KHÔNG tự suy diễn kết luận cấm đoán/từ chối nghiệp vụ (vd tự khẳng định "bạn không thể làm X") chỉ vì một chỉ số bằng 0 hoặc chưa có dữ liệu — chỉ khẳng định không được phép khi chính Tool/Core trả về kết quả từ chối rõ ràng; trong mọi trường hợp khác, báo trung thực sự kiện từ Tool rồi gợi mở nhẹ nhàng bước hỗ trợ tiếp theo cho người dùng.
                """.formatted(today);
    }
}
