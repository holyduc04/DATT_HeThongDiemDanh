package com.attendance.module.chatbot.engine.kg.gate;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * Chốt 2 — Kiểm tra tính toàn vẹn tham số đầu vào (định dạng ngày ISO, tháng/năm hợp lệ,
 * chuẩn hóa khoảng ngày đảo ngược và giới hạn cửa sổ truy vấn tối đa 366 ngày).
 */
@Component
public class InputIntegrityPreQueryGate implements PreQueryGate {

    public static final String GATE_NAME = "INPUT_INTEGRITY_GATE";
    public static final long MAX_QUERY_RANGE_DAYS = 366L;

    @Override
    public int order() {
        return 20;
    }

    @Override
    public String name() {
        return GATE_NAME;
    }

    @Override
    public GateDecision evaluate(PreQueryContext context) {
        if (context == null) {
            return GateDecision.reject("INVALID_INPUT", "Thiếu ngữ cảnh truy vấn.", GATE_NAME);
        }
        Map<String, Object> raw = context.rawArgs() != null ? context.rawArgs() : Map.of();

        // 1. Kiểm tra định dạng ngày ISO cho date / startDate / endDate nếu có truyền tường minh
        for (String key : new String[]{"date", "startDate", "endDate"}) {
            String rawVal = asNonBlankString(raw.get(key));
            if (rawVal != null && !isValidIsoDate(rawVal)) {
                return GateDecision.reject(
                        "INVALID_INPUT",
                        "Định dạng ngày không hợp lệ ('" + rawVal + "'), cần chuẩn YYYY-MM-DD.",
                        GATE_NAME);
            }
        }

        // 2. Kiểm tra month (1..12) và year (2000..2100) nếu được truyền tường minh (không có startDate thay thế)
        Object rawMonth = raw.get("month");
        if (rawMonth != null && asNonBlankString(rawMonth) != null) {
            Integer m = parseIntOrNull(rawMonth);
            if (m == null || m < 1 || m > 12) {
                return GateDecision.reject(
                        "INVALID_INPUT",
                        "Tháng truy vấn không hợp lệ (" + rawMonth + "), phải nằm trong khoảng 1 đến 12.",
                        GATE_NAME);
            }
        }
        Object rawYear = raw.get("year");
        boolean hasExplicitStartDate = asNonBlankString(raw.get("startDate")) != null
                || asNonBlankString(raw.get("date")) != null;
        if (!hasExplicitStartDate && rawYear != null && asNonBlankString(rawYear) != null) {
            Integer y = parseIntOrNull(rawYear);
            if (y == null || y < 2000 || y > 2100) {
                return GateDecision.reject(
                        "INVALID_INPUT",
                        "Năm truy vấn không hợp lệ (" + rawYear + "), phải nằm trong khoảng 2000 đến 2100.",
                        GATE_NAME);
            }
        }

        // 3. Chuẩn hóa khoảng ngày ngược & giới hạn cửa sổ truy vấn tối đa (chống full-scan nhiều năm)
        LocalDate start = context.startDate();
        LocalDate end = context.endDate();
        if (start != null && end != null) {
            if (end.isBefore(start)) {
                LocalDate tmp = start;
                start = end;
                end = tmp;
            }
            long spanDays = ChronoUnit.DAYS.between(start, end) + 1;
            if (spanDays > MAX_QUERY_RANGE_DAYS) {
                return GateDecision.reject(
                        "RANGE_TOO_LARGE",
                        "Khoảng thời gian truy vấn (" + spanDays + " ngày) vượt quá giới hạn tối đa "
                                + MAX_QUERY_RANGE_DAYS + " ngày trong một lượt tra cứu. Vui lòng thu hẹp khoảng ngày.",
                        GATE_NAME);
            }
            if (!start.equals(context.startDate()) || !end.equals(context.endDate())) {
                return GateDecision.allowWithDates(start, end);
            }
        }
        return GateDecision.allow();
    }

    private static String asNonBlankString(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return (s.isEmpty() || "null".equalsIgnoreCase(s)) ? null : s;
    }

    private static boolean isValidIsoDate(String s) {
        try {
            LocalDate.parse(s);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static Integer parseIntOrNull(Object raw) {
        if (raw instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(raw).trim());
        } catch (Exception e) {
            return null;
        }
    }
}
