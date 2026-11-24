package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;

import java.util.Collections;
import java.util.List;

/**
 * Sự kiện phát sau khi 1 lượt chat hoàn tất để các tiến trình {@code @Async}
 * thực hiện tự học (Tool-Recipe Distillation, Response-Pattern Learning độc lập từng Block/mảnh ý, Implicit Feedback)
 * mà không làm tăng độ trễ phản hồi cho người dùng.
 */
public record ChatbotTurnCompletedEvent(
        Long userId,
        String userMessage,
        CanonicalTurnBundle bundle,
        String finalReply,
        List<ToolCall> executedToolCalls,
        boolean onlineModelUsed,
        Long usedExemplarId,
        Long usedPatternId,
        ResponseTemplateSpec responseTemplateSpec,
        String templateEntityType,
        StructuredTemplateRenderer.RenderOutcome templateOutcome,
        List<StructuredTemplateRenderer.RenderedBlock> renderedBlocks
) {
    public ChatbotTurnCompletedEvent {
        executedToolCalls = executedToolCalls != null ? List.copyOf(executedToolCalls) : Collections.emptyList();
        renderedBlocks = renderedBlocks != null ? List.copyOf(renderedBlocks) : Collections.emptyList();
    }

    public ChatbotTurnCompletedEvent(
            Long userId,
            String userMessage,
            CanonicalTurnBundle bundle,
            String finalReply,
            List<ToolCall> executedToolCalls,
            boolean onlineModelUsed,
            Long usedExemplarId,
            Long usedPatternId) {
        this(userId, userMessage, bundle, finalReply, executedToolCalls, onlineModelUsed,
                usedExemplarId, usedPatternId, null, null, null, Collections.emptyList());
    }

    public ChatbotTurnCompletedEvent(
            Long userId,
            String userMessage,
            CanonicalTurnBundle bundle,
            String finalReply,
            List<ToolCall> executedToolCalls,
            boolean onlineModelUsed,
            Long usedExemplarId,
            Long usedPatternId,
            ResponseTemplateSpec responseTemplateSpec,
            String templateEntityType,
            StructuredTemplateRenderer.RenderOutcome templateOutcome) {
        this(userId, userMessage, bundle, finalReply, executedToolCalls, onlineModelUsed,
                usedExemplarId, usedPatternId, responseTemplateSpec, templateEntityType, templateOutcome, Collections.emptyList());
    }
}
