package com.attendance.module.chatbot.engine.action;

import com.attendance.module.chatbot.model.ChatbotActionJob;

/**
 * Event hậu xử lý phát ra sau khi một ChatbotActionJob hoàn tất thực thi hoặc thất bại.
 */
public record ChatbotActionCompletedEvent(
        ChatbotActionJob job,
        boolean success,
        Long resultId,
        String errorMessage
) {
}
