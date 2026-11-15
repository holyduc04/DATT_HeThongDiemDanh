package com.attendance.module.chatbot.service.prompt;

/**
 * Một khối ngữ cảnh độc lập đóng góp vào Ground-Truth Prompt gửi cho Model.
 */
public record PromptSection(
        String key,
        String title,
        String content,
        int order
) {
}
