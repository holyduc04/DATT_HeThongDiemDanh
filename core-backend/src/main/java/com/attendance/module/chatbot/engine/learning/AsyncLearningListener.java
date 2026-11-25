package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.service.ChatbotExecutionRouter;
import com.attendance.module.chatbot.service.client.ToolCall;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Listener bất đồng bộ chạy trên {@code chatbotAsyncExecutor} (0ms ảnh hưởng user):
 * 1. Safety-net ghi nhận Negative Feedback nếu sự kiện đến ngoài luồng Router.
 * 2. Chưng cất Tool-Recipe (kèm {@code StructuredQueryPlan} chuẩn) vào {@code chatbot_exemplars} + RAM Index
 *    và tách mảnh Response-Pattern vào {@code chatbot_response_patterns} + {@link StyleBucketRegistry}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AsyncLearningListener {

    private record LastUsedRefs(Long exemplarId, Long patternId) {}

    private final ToolRecipeDistiller toolRecipeDistiller;
    private final ResponseStyleDistiller responseStyleDistiller;
    private final Map<Long, LastUsedRefs> lastUsedByUser = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    @org.springframework.context.annotation.Lazy
    private ChatbotExecutionRouter chatbotExecutionRouter;

    /**
     * Xóa trạng thái lượt trước khi {@link ChatbotExecutionRouter} đã xử lý phạt trực tiếp ở cửa vào,
     * tránh phạt trùng 2 lần (double-penalization) khi sự kiện hồi phục Online hoàn tất.
     */
    public void clearLastUsed(Long userId) {
        if (userId != null) {
            lastUsedByUser.remove(userId);
        }
    }

    @Async("chatbotAsyncExecutor")
    @EventListener
    public void onTurnCompleted(ChatbotTurnCompletedEvent event) {
        if (event == null) {
            return;
        }
        try {
            String queryForLearning = event.userMessage();

            // 1. Xử lý Explicit Rejection:
            //    - Nếu đến ngoài luồng Router (lastUsedByUser còn ref) -> phạt mẫu cũ.
            //    - Nếu lượt ONLINE_RECOVERY chạy thành công -> KHÔNG bỏ qua việc học mà học lại công thức ĐÚNG
            //      gắn với câu hỏi gốc trước khi bị chê (sạch, không chứa từ bác bỏ).
            if (event.userId() != null && event.userMessage() != null
                    && ChatbotExecutionRouter.isExplicitRejection(event.userMessage())) {
                LastUsedRefs prev = lastUsedByUser.remove(event.userId());
                if (prev != null) {
                    toolRecipeDistiller.recordNegativeFeedback(prev.exemplarId());
                    responseStyleDistiller.recordNegativeFeedback(prev.patternId());
                    log.info("[SELF_LEARNING] Ghi nhận Negative Feedback cho userId={} (exemplarId={}, patternId={})",
                            event.userId(), prev.exemplarId(), prev.patternId());
                }
                String recoveredOriginalQuery = chatbotExecutionRouter != null
                        ? chatbotExecutionRouter.consumeRejectedOriginalQuery(event.userId()).orElse(null)
                        : null;
                if (recoveredOriginalQuery == null || recoveredOriginalQuery.isBlank()
                        || !event.onlineModelUsed() || event.executedToolCalls().isEmpty()) {
                    return;
                }
                queryForLearning = recoveredOriginalQuery;
            }

            if (event.userId() != null && (event.usedExemplarId() != null || event.usedPatternId() != null)) {
                lastUsedByUser.put(event.userId(), new LastUsedRefs(event.usedExemplarId(), event.usedPatternId()));
            }

            // 2. Chỉ chưng cất tri thức mới từ các lượt Online thành công có đủ Ground Truth
            if (!event.onlineModelUsed() || event.bundle() == null || !event.bundle().hasDataOrPolicyOrAction()) {
                return;
            }

            boolean allBlocksSafetyBypass = !event.renderedBlocks().isEmpty()
                    && event.renderedBlocks().stream().allMatch(b -> b == null || b.outcome().isSafetyBypass());
            if (allBlocksSafetyBypass) {
                return;
            }

            boolean cleanSinglePass = isCleanSinglePass(event);

            if (!event.executedToolCalls().isEmpty()) {
                Long learnedExemplarId = cleanSinglePass
                        ? toolRecipeDistiller.distill(
                                queryForLearning,
                                event.executedToolCalls(),
                                event.bundle().situationSignature(),
                                true)
                        : toolRecipeDistiller.distill(
                                queryForLearning,
                                event.executedToolCalls(),
                                event.bundle().situationSignature());
                // Gắn ngược exemplarId mới sinh vào lastTurnByUser để nếu user chê ngay lượt kế tiếp thì phạt & xóa tức thì
                if (learnedExemplarId != null && event.userId() != null && chatbotExecutionRouter != null) {
                    chatbotExecutionRouter.attachLearnedExemplar(event.userId(), event.userMessage(), learnedExemplarId);
                }
            }

            if (!event.renderedBlocks().isEmpty()) {
                // Tự học độc lập theo từng Block: bỏ qua mọi block bị chặn quyền/nhập nhằng/xung đột,
                // không làm ảnh hưởng đến việc học các block hợp lệ còn lại trong câu ghép!
                for (StructuredTemplateRenderer.RenderedBlock block : event.renderedBlocks()) {
                    if (block == null || block.outcome().isSafetyBypass() || block.templateSpec() == null) {
                        continue;
                    }
                    Map<String, String> extraDims = extractOpenDimensionsForBlock(event.executedToolCalls(), block.callId());
                    if (extraDims.isEmpty()) {
                        responseStyleDistiller.distillStructuredTemplate(
                                block.entityType(),
                                block.outcome().toRenderOutcome(),
                                block.templateSpec()
                        );
                    } else {
                        responseStyleDistiller.distillStructuredTemplate(
                                block.entityType(),
                                block.outcome().toRenderOutcome(),
                                block.templateSpec(),
                                extraDims
                        );
                    }
                }
            } else if (event.responseTemplateSpec() != null
                    && event.templateOutcome() != StructuredTemplateRenderer.RenderOutcome.BYPASSED_SAFETY) {
                Map<String, String> extraDims = extractOpenDimensionsForBlock(event.executedToolCalls(), null);
                if (extraDims.isEmpty()) {
                    responseStyleDistiller.distillStructuredTemplate(
                            event.templateEntityType(),
                            event.templateOutcome(),
                            event.responseTemplateSpec()
                    );
                } else {
                    responseStyleDistiller.distillStructuredTemplate(
                            event.templateEntityType(),
                            event.templateOutcome(),
                            event.responseTemplateSpec(),
                            extraDims
                    );
                }
            } else {
                responseStyleDistiller.distill(event.bundle(), event.finalReply());
            }
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Lỗi nền khi xử lý ChatbotTurnCompletedEvent: {}", e.getMessage());
        }
    }

    private static Map<String, String> extractOpenDimensionsForBlock(List<ToolCall> toolCalls, String toolCallId) {
        if (toolCalls == null || toolCalls.isEmpty()) {
            return Map.of();
        }
        ToolCall matched = null;
        if (toolCallId != null && !toolCallId.isBlank()) {
            for (ToolCall tc : toolCalls) {
                if (tc != null && toolCallId.equals(tc.id())) {
                    matched = tc;
                    break;
                }
            }
        }
        if (matched == null && toolCalls.size() == 1) {
            matched = toolCalls.get(0);
        }
        if (matched == null || matched.arguments() == null) {
            return Map.of();
        }
        Map<String, String> dims = new LinkedHashMap<>();
        Object rawOp = matched.arguments().get("queryOp");
        if (rawOp != null && !String.valueOf(rawOp).isBlank()) {
            dims.put("OP", String.valueOf(rawOp).trim().toUpperCase(Locale.ROOT));
        }
        return dims;
    }

    /**
     * Mẫu Online sạch: chỉ 1 tool call, toàn bộ block là {@code HAS_DATA} hoặc {@code EMPTY_RESULT}
     * (không có {@code UNAUTHORIZED_FULL}, {@code PARTIAL_RBAC}, {@code CLARIFICATION}, {@code DATA_CONFLICT}).
     * Cho phép auto-verify sau 1 lần kể cả khi lượt gọi duy nhất {@code execute_structured_query} đi 2 nhịp thành công sạch.
     */
    private static boolean isCleanSinglePass(ChatbotTurnCompletedEvent event) {
        if (event.executedToolCalls().size() != 1) {
            return false;
        }
        if (!event.renderedBlocks().isEmpty()) {
            return event.renderedBlocks().stream().allMatch(b ->
                    b != null
                            && (b.outcome() == StructuredTemplateRenderer.BlockOutcome.HAS_DATA
                                    || b.outcome() == StructuredTemplateRenderer.BlockOutcome.EMPTY_RESULT));
        }
        if (event.responseTemplateSpec() != null) {
            return event.templateOutcome() == StructuredTemplateRenderer.RenderOutcome.HAS_DATA
                    || event.templateOutcome() == StructuredTemplateRenderer.RenderOutcome.EMPTY_RESULT;
        }
        ToolCall onlyCall = event.executedToolCalls().get(0);
        if (onlyCall != null
                && com.attendance.module.chatbot.engine.tool.StructuredQueryTool.TOOL_NAME.equals(onlyCall.name())
                && event.bundle() != null
                && !event.bundle().databaseFactBlocks().isEmpty()
                && event.bundle().actionEnvelope() == null) {
            boolean anySafetyText = event.bundle().databaseFactBlocks().stream()
                    .filter(s -> s != null && !s.isBlank())
                    .map(s -> s.trim().toLowerCase(Locale.ROOT))
                    .anyMatch(s -> s.startsWith("bạn không có quyền")
                            || s.startsWith("không có quyền")
                            || s.startsWith("dữ liệu chi nhánh đang gán")
                            || s.startsWith("dữ liệu hiện gán")
                            || s.contains("bạn muốn tra cứu"));
            return !anySafetyText;
        }
        return false;
    }
}
