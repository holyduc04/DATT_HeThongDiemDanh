package com.attendance.module.chatbot.service.client;

import java.util.Collections;
import java.util.Map;

/**
 * Lời gọi Tool do Model yêu cầu thực thi.
 */
public record ToolCall(
        String id,
        String name,
        Map<String, Object> arguments
) {
    public ToolCall {
        arguments = arguments != null ? arguments : Collections.emptyMap();
    }
}
