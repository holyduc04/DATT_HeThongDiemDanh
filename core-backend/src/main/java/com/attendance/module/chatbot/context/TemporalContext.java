package com.attendance.module.chatbot.context;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

public record TemporalContext(
        LocalDateTime systemNow,
        Optional<LocalTime> claimedTime,
        Optional<LocalDate> claimedDate
) {
    public boolean hasTimeDiscrepancy() {
        return claimedTime
                .map(t -> Math.abs(Duration.between(t, systemNow.toLocalTime()).toMinutes()) > 5)
                .orElse(false);
    }

    public long getTimeDiscrepancyMinutes() {
        return claimedTime
                .map(t -> Duration.between(t, systemNow.toLocalTime()).toMinutes())
                .orElse(0L);
    }

    public TemporalFactCheckContext toFactCheckContext() {
        return TemporalFactCheckContext.of(systemNow, claimedTime, claimedDate);
    }
}
