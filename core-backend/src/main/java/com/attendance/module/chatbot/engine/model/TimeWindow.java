package com.attendance.module.chatbot.engine.model;

import java.time.LocalDate;
import java.time.LocalTime;

public record TimeWindow(
        String scope,
        LocalDate date,
        LocalTime time
) {
    public static TimeWindow today() {
        return new TimeWindow("TODAY", LocalDate.now(), null);
    }

    public static TimeWindow thisMonth() {
        return new TimeWindow("THIS_MONTH", LocalDate.now(), null);
    }

    public static TimeWindow at(LocalDate date, LocalTime time) {
        return new TimeWindow("SPECIFIC", date, time);
    }
}
