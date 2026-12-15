package com.attendance.module.chatbot.service.client;

import java.util.Collections;
import java.util.Map;

/**
 * Lời gọi Tool do Model yêu cầu thực thi.
 * Lưu kèm {@code thoughtSignature} (nếu nhà cung cấp như Gemini 3.x trả về) để gửi lại đúng chuẩn ở lượt kế tiếp.
 */
public record ToolCall(
        String id,
        String name,
        Map<String, Object> arguments,
        String thoughtSignature
) {
    public ToolCall {
        arguments = arguments != null ? arguments : Collections.emptyMap();
    }

    public ToolCall(String id, String name, Map<String, Object> arguments) {
        this(id, name, arguments, null);
    }
}
