package com.attendance.module.chatbot.engine.learning;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Listener bất đồng bộ chạy trên {@code chatbotAsyncExecutor} (0ms ảnh hưởng user):
 * 1. Phát hiện Implicit Negative Feedback (user bác bỏ câu trả lời lượt trước -> hạ is_verified).
 * 2. Chưng cất Tool-Recipe vào {@code chatbot_exemplars} và Response-Pattern vào {@code chatbot_response_patterns}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AsyncLearningListener {

    private static final Pattern REJECTION_SIGNAL = Pattern.compile(
            "(?iu).*(?:sai rồi|không phải|ko phải|nhầm rồi|trả lời sai|không đúng|ko đúng|tôi hỏi cái khác|chứ không phải|chứ ko phải).*"
    );

    private record LastUsedRefs(Long exemplarId, Long patternId) {}

    private final ToolRecipeDistiller toolRecipeDistiller;
    private final ResponseStyleDistiller responseStyleDistiller;
    private final Map<Long, LastUsedRefs> lastUsedByUser = new ConcurrentHashMap<>();

    @Async("chatbotAsyncExecutor")
    @EventListener
    public void onTurnCompleted(ChatbotTurnCompletedEvent event) {
        if (event == null) {
            return;
        }
        try {
            // 1. Implicit Negative Feedback cho lượt trước nếu user bác bỏ
            if (event.userId() != null && event.userMessage() != null
                    && REJECTION_SIGNAL.matcher(event.userMessage()).matches()) {
                LastUsedRefs prev = lastUsedByUser.remove(event.userId());
                if (prev != null) {
                    toolRecipeDistiller.recordNegativeFeedback(prev.exemplarId());
                    responseStyleDistiller.recordNegativeFeedback(prev.patternId());
                    log.info("[SELF_LEARNING] Ghi nhận Implicit Negative Feedback cho userId={} (exemplarId={}, patternId={})",
                            event.userId(), prev.exemplarId(), prev.patternId());
                }
                return;
            }

            if (event.userId() != null && (event.usedExemplarId() != null || event.usedPatternId() != null)) {
                lastUsedByUser.put(event.userId(), new LastUsedRefs(event.usedExemplarId(), event.usedPatternId()));
            }

            // 2. Chỉ chưng cất tri thức mới từ các lượt Online thành công có đủ Ground Truth
            if (!event.onlineModelUsed() || event.bundle() == null || !event.bundle().hasDataOrPolicyOrAction()) {
                return;
            }
            if (!event.executedToolCalls().isEmpty()) {
                toolRecipeDistiller.distill(
                        event.userMessage(),
                        event.executedToolCalls(),
                        event.bundle().situationSignature()
                );
            }
            if (!event.renderedBlocks().isEmpty()) {
                // Tự học độc lập theo từng Block: bỏ qua mọi block bị chặn quyền/nhập nhằng/xung đột,
                // không làm ảnh hưởng đến việc học các block hợp lệ còn lại trong câu ghép!
                for (StructuredTemplateRenderer.RenderedBlock block : event.renderedBlocks()) {
                    if (block == null || block.outcome().isSafetyBypass() || block.templateSpec() == null) {
                        continue;
                    }
                    responseStyleDistiller.distillStructuredTemplate(
                            block.entityType(),
                            block.outcome().toRenderOutcome(),
                            block.templateSpec()
                    );
                }
            } else if (event.responseTemplateSpec() != null
                    && event.templateOutcome() != StructuredTemplateRenderer.RenderOutcome.BYPASSED_SAFETY) {
                responseStyleDistiller.distillStructuredTemplate(
                        event.templateEntityType(),
                        event.templateOutcome(),
                        event.responseTemplateSpec()
                );
            } else {
                responseStyleDistiller.distill(event.bundle(), event.finalReply());
            }
        } catch (Exception e) {
            log.debug("[SELF_LEARNING] Lỗi nền khi xử lý ChatbotTurnCompletedEvent: {}", e.getMessage());
        }
    }
}
