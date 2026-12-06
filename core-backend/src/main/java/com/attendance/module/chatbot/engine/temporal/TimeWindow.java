package com.attendance.module.chatbot.engine.temporal;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Cửa sổ thời gian trực giao (Orthogonal Temporal Dimension):
 * Tách biệt hoàn toàn thời gian khảo sát khỏi định nghĩa vị từ thuộc tính.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TimeWindow(
        @JsonProperty("scope") String scope,
        @JsonProperty("date") LocalDate date,
        @JsonProperty("time") LocalTime time,
        @JsonProperty("startDate") LocalDate startDate,
        @JsonProperty("endDate") LocalDate endDate
) {
    @JsonCreator
    public TimeWindow {}
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public TimeWindow(String scope, LocalDate date, LocalTime time) {
        this(scope, date, time, date, date);
    }

    public static TimeWindow of(LocalDate startDate, LocalDate endDate, LocalTime time) {
        LocalDate effectiveStart = startDate != null ? startDate : (endDate != null ? endDate : LocalDate.now());
        LocalDate effectiveEnd = endDate != null ? endDate : effectiveStart;
        if (effectiveEnd.isBefore(effectiveStart)) {
            LocalDate tmp = effectiveStart;
            effectiveStart = effectiveEnd;
            effectiveEnd = tmp;
        }
        String normalizedScope = effectiveStart.equals(effectiveEnd) ? "SPECIFIC" : "RANGE";
        return new TimeWindow(normalizedScope, effectiveStart, time, effectiveStart, effectiveEnd);
    }

    public static TimeWindow relative(String unit, int offset, LocalTime time) {
        if (unit == null || unit.isBlank()) {
            throw new IllegalArgumentException("Missing time unit");
        }
        LocalDate now = LocalDate.now();
        return switch (unit.trim().toUpperCase()) {
            case "DAY" -> {
                LocalDate target = now.plusDays(offset);
                String scope = offset == 0 ? "TODAY" : (offset == -1 ? "YESTERDAY" : (offset == 1 ? "TOMORROW" : "SPECIFIC"));
                yield new TimeWindow(scope, target, time, target, target);
            }
            case "WEEK" -> {
                LocalDate target = now.plusWeeks(offset);
                LocalDate start = target.with(DayOfWeek.MONDAY);
                LocalDate end = target.with(DayOfWeek.SUNDAY);
                String scope = offset == 0 ? "THIS_WEEK" : (offset == -1 ? "LAST_WEEK" : (offset == 1 ? "NEXT_WEEK" : "RANGE"));
                yield new TimeWindow(scope, start, time, start, end);
            }
            case "MONTH" -> {
                java.time.YearMonth ym = java.time.YearMonth.from(now).plusMonths(offset);
                LocalDate start = ym.atDay(1);
                LocalDate end = ym.atEndOfMonth();
                LocalDate ref = offset == 0 ? now : start;
                String scope = offset == 0 ? "THIS_MONTH" : "MONTH";
                yield new TimeWindow(scope, ref, time, start, end);
            }
            case "YEAR" -> {
                int year = now.getYear() + offset;
                LocalDate start = LocalDate.of(year, 1, 1);
                LocalDate end = LocalDate.of(year, 12, 31);
                yield new TimeWindow("RANGE", start, time, start, end);
            }
            default -> throw new IllegalArgumentException("Unknown time unit: " + unit);
        };
    }

    public static TimeWindow today() {
        return relative("DAY", 0, null);
    }

    public static TimeWindow yesterday() {
        return relative("DAY", -1, null);
    }

    public static TimeWindow tomorrow() {
        return relative("DAY", 1, null);
    }

    public static TimeWindow thisWeek() {
        return relative("WEEK", 0, null);
    }

    public static TimeWindow nextWeek() {
        return relative("WEEK", 1, null);
    }

    public static TimeWindow lastWeek() {
        return relative("WEEK", -1, null);
    }

    public static TimeWindow thisMonth() {
        return relative("MONTH", 0, null);
    }

    public static TimeWindow monthOf(LocalDate anyDateInMonth) {
        LocalDate target = anyDateInMonth != null ? anyDateInMonth : LocalDate.now();
        LocalDate start = target.withDayOfMonth(1);
        LocalDate end = target.withDayOfMonth(target.lengthOfMonth());
        return new TimeWindow("MONTH", target, null, start, end);
    }

    public static TimeWindow at(LocalDate date, LocalTime time) {
        return of(date, date, time);
    }

    public static TimeWindow range(String scope, LocalDate startDate, LocalDate endDate) {
        TimeWindow base = of(startDate, endDate, null);
        return scope != null && !scope.isBlank()
                ? new TimeWindow(scope, base.date(), null, base.startDate(), base.endDate())
                : base;
    }

    public boolean isRange() {
        return startDate != null && endDate != null && !startDate.equals(endDate);
    }

    public boolean isSingleDay() {
        return startDate == null || endDate == null || startDate.equals(endDate);
    }

    public boolean isFullMonth() {
        if (startDate == null || endDate == null) {
            return false;
        }
        return startDate.getYear() == endDate.getYear()
                && startDate.getMonth() == endDate.getMonth()
                && startDate.getDayOfMonth() == 1
                && endDate.getDayOfMonth() == endDate.lengthOfMonth();
    }

    public boolean isFullYear() {
        return startDate != null && endDate != null
                && startDate.getYear() == endDate.getYear()
                && startDate.getDayOfYear() == 1
                && endDate.getMonthValue() == 12
                && endDate.getDayOfMonth() == 31;
    }

    public boolean isFuture() {
        LocalDate ref = endDate != null ? endDate : date;
        return ref != null && ref.isAfter(LocalDate.now());
    }

    public boolean isPast() {
        LocalDate ref = endDate != null ? endDate : date;
        return ref != null && ref.isBefore(LocalDate.now());
    }

    public boolean isToday() {
        LocalDate target = date != null ? date : startDate;
        return isSingleDay() && (target == null || target.equals(LocalDate.now()));
    }

    public boolean isTomorrow() {
        LocalDate target = date != null ? date : startDate;
        return isSingleDay() && target != null && target.equals(LocalDate.now().plusDays(1));
    }

    public boolean isYesterday() {
        LocalDate target = date != null ? date : startDate;
        return isSingleDay() && target != null && target.equals(LocalDate.now().minusDays(1));
    }

    public String describeDateLabel() {
        LocalDate now = LocalDate.now();
        if (isRange()) {
            LocalDate thisWeekStart = now.with(DayOfWeek.MONDAY);
            LocalDate thisWeekEnd = now.with(DayOfWeek.SUNDAY);
            if (startDate.equals(thisWeekStart) && endDate.equals(thisWeekEnd)) {
                return String.format("trong tuần này (từ ngày %s đến %s)",
                        startDate.format(DATE_FMT), endDate.format(DATE_FMT));
            }
            if (startDate.equals(thisWeekStart.plusWeeks(1)) && endDate.equals(thisWeekEnd.plusWeeks(1))) {
                return String.format("trong tuần sau (từ ngày %s đến %s)",
                        startDate.format(DATE_FMT), endDate.format(DATE_FMT));
            }
            if (startDate.equals(thisWeekStart.minusWeeks(1)) && endDate.equals(thisWeekEnd.minusWeeks(1))) {
                return String.format("trong tuần trước (từ ngày %s đến %s)",
                        startDate.format(DATE_FMT), endDate.format(DATE_FMT));
            }
            if (isFullMonth()) {
                return String.format("trong tháng %d/%d", startDate.getMonthValue(), startDate.getYear());
            }
            if (isFullYear()) {
                return String.format("trong năm %d", startDate.getYear());
            }
            return String.format("từ ngày %s đến %s", startDate.format(DATE_FMT), endDate.format(DATE_FMT));
        }

        LocalDate target = date != null ? date : (startDate != null ? startDate : now);
        String dateStr = target.format(DATE_FMT);
        if (target.equals(now.minusDays(1))) {
            return "Hôm qua (" + dateStr + ")";
        }
        if (target.equals(now.plusDays(1))) {
            return "Ngày mai (" + dateStr + ")";
        }
        if (target.equals(now)) {
            return "Hôm nay (" + dateStr + ")";
        }
        return "Ngày " + dateStr;
    }
}
