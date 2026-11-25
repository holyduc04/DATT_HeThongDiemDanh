package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.SituationalContextResolver;
import com.attendance.module.chatbot.engine.learning.ChatbotTurnCompletedEvent;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.PolicySearchTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.service.client.*;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Bộ điều phối Online Unified Loop (Tool Calling) — hợp nhất Query, Policy RAG và Action thành 1 vòng lặp duy nhất.
 * Mọi Tool đều fill dữ kiện vào cùng {@link CanonicalTurnBundle} trên Bản Nháp Hội Tụ 2 Nhịp
 * ({@link com.attendance.module.chatbot.engine.context.TurnDraftBoard}) như luồng Offline;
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

    @Autowired(required = false)
    private SituationalContextResolver situationalContextResolver;

    @Autowired(required = false)
    private ActionRegistry actionRegistry;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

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

    private SituationalContextResolver resolveSituationalResolver() {
        if (situationalContextResolver != null) {
            return situationalContextResolver;
        }
        return new SituationalContextResolver(conversationEntityMemory, actionRegistry, dataScopeService);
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
                currentUser, today, authorizedPolicyIds, contactAdvice,
                userMessage, resolveSituationalResolver()
        );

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
        boolean encounteredModelError = false;
        List<ToolCall> allExecutedCalls = new ArrayList<>();

        // [PERF - SPECULATIVE PREFETCH] Trong lúc chờ LLM bước 1, bắn song song tìm sẵn Policy RAG trong RAM
        if (policyEmbeddingService != null && parallelExecutor != null
                && authorizedPolicyIds != null && !authorizedPolicyIds.isEmpty()
                && userMessage != null
                && (userMessage.matches("(?iu).*(?:quy chế|quy định|nội quy|phạt|chế độ|phúc lợi|chính sách|điều khoản).*")
                        || SituationalContextResolver.isSituationalInquiry(userMessage))) {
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
                    return AgentLoopOutcome.emptyNoError();
                }
                boolean cacheable = isPublicPolicyCacheable(userMessage, allExecutedCalls, bundle);
                if (turn.text() != null && !turn.text().isBlank()) {
                    // [SELF_LEARNING] Phát event bất đồng bộ để học Tool-Recipe + Response-Pattern ở nền
                    publishLearningEvent(currentUser, userMessage, bundle, turn.text(), allExecutedCalls);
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

            // [PERF - PARALLEL TOOL CALLS] Nếu Model gọi >= 2 tool cùng lúc -> chạy song song bằng Virtual Threads,
            // gắn chính xác orderIndex (0..N-1) để ghép Multi-Block đúng thứ tự câu hỏi gốc của user.
            List<String> results;
            if (calls.size() > 1 && parallelExecutor != null) {
                List<CompletableFuture<String>> futures = new ArrayList<>(calls.size());
                for (int idx = 0; idx < calls.size(); idx++) {
                    final ToolCall call = calls.get(idx);
                    final int orderIdx = idx;
                    futures.add(supplyAsyncWithContext(() -> {
                        toolCtx.beginCall(call.id(), orderIdx);
                        try {
                            return toolRegistry.execute(call.name(), toolCtx, call.arguments());
                        } finally {
                            toolCtx.endCall();
                        }
                    }));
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

            // [CHỐT KIỂM CHỨNG 4 — SINGLE-PASS FAST SEAL vs GROUNDED REASONING 3 TẦNG]
            // - Nếu toàn bộ ô nháp đều Fast Seal ở Nhịp 1 (DIRECT_MODE, không chạm biên, hoặc thuộc diện isSafetyBypass) ->
            //   ghép nối đúng thứ tự gốc, cắt outro trung gian và trả ngay trong 1 lượt LLM duy nhất!
            // - Nếu lượt hỏi thuộc SITUATIONAL_MODE hoặc có ô hội tụ ở Nhịp 2 (hitBoundaryState, vd LEAVE_BALANCE == 0) ->
            //   KHÔNG cắt non ở step 0 để Online Model ở step 1 tổng hợp theo Grounded Reasoning 3 tầng.
            boolean allStructuredQueries = !calls.isEmpty() && calls.stream()
                    .allMatch(c -> com.attendance.module.chatbot.engine.tool.StructuredQueryTool.TOOL_NAME.equals(c.name()));
            boolean requiresGroundedSynthesis = toolCtx.getDraftBoard().requiresGroundedReasoningSynthesis();
            if (step == 0 && allStructuredQueries && !requiresGroundedSynthesis
                    && toolCtx.hasRenderedBlocksForAllCalls(calls.size())) {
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
                    log.info("[UNIFIED_TOOL_CALL] Single-Pass Multi-Block Fast-Seal thành công ở step 0 ({} block, 1 lượt LLM duy nhất).",
                            orderedBlocks.size());
                    publishLearningEvent(
                            currentUser, userMessage, bundle, assembledReply, allExecutedCalls,
                            firstLearnBlock != null ? firstLearnBlock.templateSpec() : null,
                            firstLearnBlock != null ? firstLearnBlock.entityType() : null,
                            firstLearnBlock != null ? firstLearnBlock.outcome().toRenderOutcome() : com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.RenderOutcome.BYPASSED_SAFETY,
                            orderedBlocks
                    );
                    return AgentLoopOutcome.success(ChatResponse.builder()
                            .reply(assembledReply)
                            .fallback(false)
                            .sources(bundle.sources())
                            .actionDraft(bundle.actionDraft())
                            .contactAdvice(contactAdvice)
                            .build(), false);
                }
            }
        }

        // Fallback an toàn nếu Model không trả thêm lượt ở step >= 1: ưu tiên lắp ghép các RenderedBlock đã bồi Nhịp 2
        List<com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer.RenderedBlock> fallbackBlocks =
                toolCtx.getOrderedRenderedBlocks();
        if (!fallbackBlocks.isEmpty()) {
            var assembledFallback = new com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer()
                    .assembleBlocks(fallbackBlocks);
            if (assembledFallback.isPresent()) {
                CanonicalTurnBundle bundle = toolCtx.toCanonicalTurnBundle();
                return AgentLoopOutcome.success(ChatResponse.builder()
                        .reply(assembledFallback.get())
                        .fallback(false)
                        .sources(bundle.sources())
                        .actionDraft(bundle.actionDraft())
                        .contactAdvice(contactAdvice)
                        .build(), isPublicPolicyCacheable(userMessage, allExecutedCalls, bundle));
            }
        }

        CanonicalTurnBundle fallbackBundle = toolCtx.toCanonicalTurnBundle();
        if (fallbackBundle.hasDataOrPolicyOrAction() && fallbackBundle.canonicalReply() != null) {
            return AgentLoopOutcome.success(
                    fallbackBundle.toChatResponse(false),
                    isPublicPolicyCacheable(userMessage, allExecutedCalls, fallbackBundle));
        }
        if (invokedAnyTool && lastToolSummary != null && !lastToolSummary.isBlank()) {
            return AgentLoopOutcome.success(ChatResponse.builder()
                    .reply(lastToolSummary)
                    .fallback(false)
                    .sources(fallbackBundle.sources())
                    .actionDraft(fallbackBundle.actionDraft())
                    .contactAdvice(contactAdvice)
                    .build(), isPublicPolicyCacheable(userMessage, allExecutedCalls, fallbackBundle));
        }
        return encounteredModelError ? AgentLoopOutcome.error() : AgentLoopOutcome.emptyNoError();
    }

    static boolean isPublicPolicyCacheable(
            String userMessage,
            List<ToolCall> executedCalls,
            CanonicalTurnBundle bundle) {
        if (executedCalls == null || executedCalls.isEmpty() || bundle == null) {
            return false;
        }
        boolean onlyPolicySearch = executedCalls.stream()
                .allMatch(c -> c != null && PolicySearchTool.TOOL_NAME.equals(c.name()));
        if (!onlyPolicySearch) {
            return false;
        }
        return bundle.databaseFactBlocks().isEmpty()
                && bundle.actionDraft() == null
                && bundle.sources() != null && !bundle.sources().isEmpty()
                && !SituationalContextResolver.hasContextualCarryOverCue(userMessage);
    }

    private <T> CompletableFuture<T> supplyAsyncWithContext(Supplier<T> supplier) {
        String inheritedConversationId = conversationEntityMemory != null ? conversationEntityMemory.currentConversationId() : null;
        SecurityContext inheritedSecurityContext = SecurityContextHolder.getContext();
        return CompletableFuture.supplyAsync(() -> {
            String previousConversationId = conversationEntityMemory != null ? conversationEntityMemory.currentConversationId() : null;
            if (conversationEntityMemory != null) {
                conversationEntityMemory.useConversation(inheritedConversationId);
            }
            SecurityContext previousSecurityContext = SecurityContextHolder.getContext();
            if (inheritedSecurityContext != null && inheritedSecurityContext.getAuthentication() != null) {
                SecurityContextHolder.setContext(inheritedSecurityContext);
            }
            try {
                return supplier.get();
            } finally {
                if (conversationEntityMemory != null) {
                    conversationEntityMemory.useConversation(previousConversationId);
                }
                if (previousSecurityContext != null && previousSecurityContext.getAuthentication() != null) {
                    SecurityContextHolder.setContext(previousSecurityContext);
                } else {
                    SecurityContextHolder.clearContext();
                }
            }
        }, parallelExecutor);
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
                7. BẮT BUỘC gọi Tool (`execute_structured_query` hoặc `search_policy`) cho MỌI yêu cầu tra cứu dữ liệu hệ thống (nhân viên, phòng ban, chi nhánh, lương, công, phép, ca làm, quy chế) để lấy Ground Truth mới nhất — tuyệt đối không tự trả lời chay bằng cách chép lại lịch sử hội thoại cũ.
                8. Khi gọi `execute_structured_query`, dùng đúng bộ lọc Domain `filter: { self, userName, departmentName, branchName, jobTitle }`:
                   - Mọi câu hỏi về con người (nhân viên, trưởng phòng, giám đốc chi nhánh, lãnh đạo đơn vị, chuyên viên...) đi 1 cửa `entity: "USER"` + `filter` theo đơn vị/chức danh (`branchName`, `departmentName`, `jobTitle`).
                   - Bỏ trống `filter: {}` khi hỏi toàn bộ danh sách của Domain (toàn bộ nhân viên / phòng ban / chi nhánh); chỉ đặt `self: true` khi thực sự hỏi dữ liệu của bản thân.
                   - TUYỆT ĐỐI KHÔNG tự đoán hoặc điền `userName` từ lịch sử chat khi câu hỏi chỉ nêu chức danh/đơn vị (vd: hỏi "giám đốc chi nhánh Hà Nội" thì truyền `branchName: "Chi nhánh Hà Nội", jobTitle: "Giám đốc Chi nhánh"`, KHÔNG điền `userName`).
                7. Kể cả khi tên/email của một người, phòng ban hoặc chi nhánh đã xuất hiện ở lượt hội thoại trước, khi người dùng hỏi tiếp thông tin/liên hệ/chi tiết về thực thể đó (vd: "người này", "anh/chị này", "phòng đó"), BẮT BUỘC vẫn phải gọi Tool `execute_structured_query` (truyền rõ `entity`, `origin`, `targetName`, `aspects`) để lấy đầy đủ dữ liệu chuẩn từ CSDL thay vì trả lời chay từ lịch sử chat.
                8. Khi gọi `execute_structured_query`, BẮT BUỘC truyền kèm `responseTemplate` gồm đủ `hasDataTemplate` (`intro`, `clauses` theo từng `Entity.aspect`, `outro`) và `noDataTemplate` (`emptyText`, `suggestion`) dùng placeholder `{{Entity.aspect}}` / `{{TARGET_NAME}}` / `{{TIME_WINDOW}}` để hệ thống tự điền dữ kiện thật sau RBAC và phản hồi ngay trong 1 lượt.
                9. GIỌNG ĐIỆU & KỶ LUẬT SUY LUẬN (MỌI MIỀN NGHIỆP VỤ): Luôn trả lời lịch sự, mang tính hỗ trợ; hiển thị số gọn gàng (bỏ `.0` thừa với số nguyên). Tuyệt đối KHÔNG tự suy diễn kết luận cấm đoán/từ chối nghiệp vụ (vd tự khẳng định "bạn không thể làm X") chỉ vì một chỉ số bằng 0 hoặc chưa có dữ liệu — chỉ khẳng định không được phép khi chính Tool/Core trả về kết quả từ chối rõ ràng; trong mọi trường hợp khác, báo trung thực sự kiện từ Tool rồi gợi mở nhẹ nhàng bước hỗ trợ tiếp theo cho người dùng.
                10. BẮT BUỘC GỌI `search_policy` CHO MỌI CÂU HỎI QUY CHẾ / TÌNH HUỐNG: Với mọi câu hỏi liên quan đến quy chế, nội quy, mức phạt, thời gian linh hoạt, tình huống đi muộn, nghỉ phép, chấm công hoặc câu giả định (kể cả khi người dùng gõ sai chính tả nhẹ như "nếi", "ko", hoặc vừa hỏi chủ đề tương tự ở lượt gần đó), BẮT BUỘC phải gọi Tool `search_policy` để lấy căn cứ Ground Truth mới nhất trước khi trả lời — tuyệt đối không trả lời chay từ trí nhớ hay lịch sử chat.
                """.formatted(today);
    }
}
