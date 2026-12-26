package com.attendance.module.chatbot.engine.kg.gate;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Kết quả quyết định của 1 {@link PreQueryGate} hoặc toàn chuỗi {@link GraphPreQueryGatePipeline}.
 */
public record GateDecision(
        boolean allowed,
        String statusCode,
        String message,
        String blockedByGate,
        LocalDate adjustedStartDate,
        LocalDate adjustedEndDate
) {
    public static GateDecision allow() {
        return new GateDecision(true, "OK", null, null, null, null);
    }

    public static GateDecision allowWithDates(LocalDate startDate, LocalDate endDate) {
        return new GateDecision(true, "OK", null, null, startDate, endDate);
    }

    public static GateDecision reject(String statusCode, String message, String gateName) {
        return new GateDecision(false, statusCode, message, gateName, null, null);
    }

    public Map<String, Object> toBlockedPayload(String domain) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", statusCode != null ? statusCode : "BLOCKED");
        out.put("found", false);
        out.put("canSubmit", false);
        out.put("blocked", true);
        if (domain != null) out.put("domain", domain);
        if (blockedByGate != null) out.put("blockedByGate", blockedByGate);
        out.put("message", message != null ? message : "Yêu cầu truy vấn không hợp lệ.");
        return out;
    }
}
