package com.attendance.module.chatbot.engine.temporal;

import java.time.DayOfWeek;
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
        LocalTime time,
        LocalDate startDate,
        LocalDate endDate
) {
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public TimeWindow(String scope, LocalDate date, LocalTime time) {
        this(scope, date, time, date, date);
    }

    public static TimeWindow today() {
        return new TimeWindow("TODAY", LocalDate.now(), null);
    }

    public static TimeWindow yesterday() {
        return new TimeWindow("YESTERDAY", LocalDate.now().minusDays(1), null);
    }

    public static TimeWindow tomorrow() {
        return new TimeWindow("TOMORROW", LocalDate.now().plusDays(1), null);
    }

    public static TimeWindow thisWeek() {
        LocalDate now = LocalDate.now();
        LocalDate start = now.with(DayOfWeek.MONDAY);
        LocalDate end = now.with(DayOfWeek.SUNDAY);
        return new TimeWindow("THIS_WEEK", start, null, start, end);
    }

    public static TimeWindow nextWeek() {
        LocalDate next = LocalDate.now().plusWeeks(1);
        LocalDate start = next.with(DayOfWeek.MONDAY);
        LocalDate end = next.with(DayOfWeek.SUNDAY);
        return new TimeWindow("NEXT_WEEK", start, null, start, end);
    }

    public static TimeWindow lastWeek() {
        LocalDate prev = LocalDate.now().minusWeeks(1);
        LocalDate start = prev.with(DayOfWeek.MONDAY);
        LocalDate end = prev.with(DayOfWeek.SUNDAY);
        return new TimeWindow("LAST_WEEK", start, null, start, end);
    }

    public static TimeWindow thisMonth() {
        LocalDate now = LocalDate.now();
        LocalDate start = now.withDayOfMonth(1);
        LocalDate end = now.withDayOfMonth(now.lengthOfMonth());
        return new TimeWindow("THIS_MONTH", now, null, start, end);
    }

    public static TimeWindow monthOf(LocalDate anyDateInMonth) {
        LocalDate target = anyDateInMonth != null ? anyDateInMonth : LocalDate.now();
        LocalDate start = target.withDayOfMonth(1);
        LocalDate end = target.withDayOfMonth(target.lengthOfMonth());
        return new TimeWindow("MONTH", target, null, start, end);
    }

    public static TimeWindow at(LocalDate date, LocalTime time) {
        return new TimeWindow("SPECIFIC", date, time, date, date);
    }

    public static TimeWindow range(String scope, LocalDate startDate, LocalDate endDate) {
        return new TimeWindow(scope != null ? scope : "RANGE", startDate, null, startDate, endDate);
    }

    public boolean isRange() {
        return startDate != null && endDate != null && !startDate.equals(endDate);
    }

    public boolean isFuture() {
        return date != null && date.isAfter(LocalDate.now());
    }

    public boolean isPast() {
        return date != null && date.isBefore(LocalDate.now());
    }

    public boolean isToday() {
        return (date == null || date.equals(LocalDate.now())) && !isRange();
    }

    public String describeDateLabel() {
        if ("THIS_WEEK".equalsIgnoreCase(scope)) {
            return String.format("trong tuần này (từ ngày %s đến %s)",
                    startDate.format(DATE_FMT), endDate.format(DATE_FMT));
        }
        if ("NEXT_WEEK".equalsIgnoreCase(scope)) {
            return String.format("trong tuần sau (từ ngày %s đến %s)",
                    startDate.format(DATE_FMT), endDate.format(DATE_FMT));
        }
        if ("LAST_WEEK".equalsIgnoreCase(scope)) {
            return String.format("trong tuần trước (từ ngày %s đến %s)",
                    startDate.format(DATE_FMT), endDate.format(DATE_FMT));
        }
        if ("THIS_MONTH".equalsIgnoreCase(scope) || "MONTH".equalsIgnoreCase(scope)) {
            return String.format("trong tháng %d/%d", date != null ? date.getMonthValue() : LocalDate.now().getMonthValue(),
                    date != null ? date.getYear() : LocalDate.now().getYear());
        }
        if (isRange()) {
            return String.format("từ ngày %s đến %s", startDate.format(DATE_FMT), endDate.format(DATE_FMT));
        }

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
