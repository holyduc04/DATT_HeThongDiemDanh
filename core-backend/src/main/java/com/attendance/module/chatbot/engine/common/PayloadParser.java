package com.attendance.module.chatbot.engine.common;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * Helper dùng chung để đọc và parse an toàn các kiểu dữ liệu từ Map payload/pathParams.
 */
public final class PayloadParser {

    private PayloadParser() {
    }

    public static String getString(Map<String, Object> map, String key) {
        if (map == null || key == null) return "";
        Object raw = map.get(key);
        return raw != null ? String.valueOf(raw).trim() : "";
    }

    public static LocalDate getDate(Map<String, Object> map, String key) {
        String s = getString(map, key);
        if (s.isEmpty()) return null;
        try {
            return LocalDate.parse(s.length() >= 10 ? s.substring(0, 10) : s);
        } catch (Exception e) {
            return null;
        }
    }

    public static Long getLong(Map<String, Object> map, String key) {
        if (map == null || key == null) return null;
        Object raw = map.get(key);
        if (raw == null) return null;
        if (raw instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (Exception e) {
            return null;
        }
    }

    public static int getInt(Map<String, Object> map, String key, int fallback) {
        if (map == null || key == null) return fallback;
        Object raw = map.get(key);
        if (raw == null) return fallback;
        if (raw instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(raw).trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    public static BigDecimal getDecimal(Map<String, Object> map, String key) {
        if (map == null || key == null) return null;
        Object raw = map.get(key);
        if (raw == null) return null;
        if (raw instanceof BigDecimal bd) return bd;
        if (raw instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try {
            String cleaned = String.valueOf(raw).trim().replace(",", "").replace(" ", "");
            return cleaned.isEmpty() ? null : new BigDecimal(cleaned);
        } catch (Exception e) {
            return null;
        }
    }
}
