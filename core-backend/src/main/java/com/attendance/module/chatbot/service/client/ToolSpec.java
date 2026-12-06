package com.attendance.module.chatbot.service.client;

import java.util.Map;

/**
 * Đặc tả một Tool cung cấp cho Model trong vòng lặp Tool Calling.
 */
public record ToolSpec(
        String name,
        String description,
        Map<String, Object> parametersSchema
) {
}
