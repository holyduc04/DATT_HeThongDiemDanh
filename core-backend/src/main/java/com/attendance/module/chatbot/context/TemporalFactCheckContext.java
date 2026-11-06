package com.attendance.module.chatbot.context;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

/**
 * Ngữ cảnh đối chiếu sự thật thời gian: Server Time thực tế vs Giờ người dùng khẳng định (Claimed Time).
 */
public record TemporalFactCheckContext(
        LocalDateTime systemNow,
        Optional<LocalTime> claimedTime,
        Optional<LocalDate> claimedDate,
        boolean hasTimeDiscrepancy,
        long timeDiscrepancyMinutes
) {
    public static TemporalFactCheckContext of(LocalDateTime now, Optional<LocalTime> claimedTime, Optional<LocalDate> claimedDate) {
        boolean discrepancy = claimedTime
                .map(t -> Math.abs(Duration.between(t, now.toLocalTime()).toMinutes()) > 5)
                .orElse(false);
        long diffMinutes = claimedTime
                .map(t -> Duration.between(t, now.toLocalTime()).toMinutes())
                .orElse(0L);
        return new TemporalFactCheckContext(now, claimedTime, claimedDate, discrepancy, diffMinutes);
    }

    public boolean hasDiscrepancy() {
        return hasTimeDiscrepancy;
    }

    public long getTimeDiscrepancyMinutes() {
        return timeDiscrepancyMinutes;
    }
}
