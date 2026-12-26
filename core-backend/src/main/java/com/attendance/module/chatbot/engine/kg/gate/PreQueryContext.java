package com.attendance.module.chatbot.engine.kg.gate;

import com.attendance.module.auth.model.User;

import java.time.LocalDate;
import java.util.Map;

/**
 * Ngữ cảnh bất biến đi qua chuỗi {@link GraphPreQueryGatePipeline} ở biên Lõi Hexagon (trước khi chạm DB).
 */
public record PreQueryContext(
        String domain,
        User currentUser,
        LocalDate today,
        Map<String, Object> rawArgs,
        LocalDate startDate,
        LocalDate endDate,
        Integer month,
        Integer year
) {
    public PreQueryContext withDates(LocalDate newStart, LocalDate newEnd) {
        return new PreQueryContext(domain, currentUser, today, rawArgs, newStart, newEnd, month, year);
    }

    public String normalizedDomain() {
        return domain != null ? domain.trim().toUpperCase(java.util.Locale.ROOT) : "";
    }
}
