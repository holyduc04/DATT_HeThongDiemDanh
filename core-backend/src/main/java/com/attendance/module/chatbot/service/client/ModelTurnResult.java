package com.attendance.module.chatbot.service.client;

import java.util.Collections;
import java.util.List;

/**
 * Kết quả một lượt gọi Model: có thể là văn bản trả lời cuối cùng hoặc danh sách ToolCall cần Core thực thi.
 */
public record ModelTurnResult(
        String text,
        List<ToolCall> toolCalls
) {
    public ModelTurnResult {
        toolCalls = toolCalls != null ? toolCalls : Collections.emptyList();
    }

    public boolean hasToolCalls() {
        return toolCalls != null && !toolCalls.isEmpty();
    }
}
