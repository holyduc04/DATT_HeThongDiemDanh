package com.attendance.module.chatbot.engine.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Khung JSON chuẩn cho các Read Tool:
 * - found: DB đã có bản ghi cho kỳ/năm đang hỏi hay chưa.
 * - canSubmit: có đủ điều kiện gửi đơn liên quan hay không.
 * - reason: lý do cụ thể khi found=false hoặc canSubmit=false.
 * - data: toàn bộ trường dữ liệu gốc của tool (giữ nguyên status thật của DB).
 */
public record ToolResponse(
        boolean found,
        boolean canSubmit,
        String reason,
        Map<String, Object> data
) {
    public static ToolResponse ready(Map<String, Object> data) {
        return new ToolResponse(true, true, null, data);
    }

    public static ToolResponse from(PeriodInfo info, Map<String, Object> data) {
        if (info == null) {
            return ready(data);
        }
        return new ToolResponse(info.exists(), !info.blocked(), info.message(), data);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("found", found);
        map.put("canSubmit", canSubmit);
        if (reason != null && !reason.isBlank()) {
            map.put("reason", reason);
        }
        if (data != null) {
            map.putAll(data);
        }
        return map;
    }
}
