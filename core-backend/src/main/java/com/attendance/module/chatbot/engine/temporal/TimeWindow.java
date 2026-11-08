package com.attendance.module.chatbot.engine.temporal;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Cửa sổ thời gian trực giao (Orthogonal Temporal Dimension):
 * Tách biệt hoàn toàn thời gian khảo sát khỏi định nghĩa vị từ thuộc tính.
 */
public record TimeWindow(
        String scope,
        LocalDate date,
        LocalTime time
) {
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public static TimeWindow today() {
        return new TimeWindow("TODAY", LocalDate.now(), null);
    }

    public static TimeWindow yesterday() {
        return new TimeWindow("YESTERDAY", LocalDate.now().minusDays(1), null);
    }

    public static TimeWindow tomorrow() {
        return new TimeWindow("TOMORROW", LocalDate.now().plusDays(1), null);
    }

    public static TimeWindow thisMonth() {
        return new TimeWindow("THIS_MONTH", LocalDate.now(), null);
    }

    public static TimeWindow at(LocalDate date, LocalTime time) {
        return new TimeWindow("SPECIFIC", date, time);
    }

    public boolean isFuture() {
        return date != null && date.isAfter(LocalDate.now());
    }

    public boolean isPast() {
        return date != null && date.isBefore(LocalDate.now());
    }

    public boolean isToday() {
        return date == null || date.equals(LocalDate.now());
    }

    public String describeDateLabel() {
        LocalDate target = date != null ? date : LocalDate.now();
        String dateStr = target.format(DATE_FMT);
        if ("YESTERDAY".equalsIgnoreCase(scope) || target.equals(LocalDate.now().minusDays(1))) {
            return "Hôm qua (" + dateStr + ")";
        }
        if ("TOMORROW".equalsIgnoreCase(scope) || target.equals(LocalDate.now().plusDays(1))) {
            return "Ngày mai (" + dateStr + ")";
        }
        if ("TODAY".equalsIgnoreCase(scope) || target.equals(LocalDate.now())) {
            return "Hôm nay (" + dateStr + ")";
        }
        return "Ngày " + dateStr;
    }
}
