package com.attendance.module.chatbot.engine.tool;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Trạng thái diễn biến động trên Turn Blackboard, hỗ trợ tự chiếu (project)
 * sang bộ khung tham số cố định ({@code requiredInputKeys}) của từng Domain đích.
 */
public record DomainContextRequest(
        ToolExecutionContext executionContext,
        Map<String, Object> attributes
) {
    public static final String KEY_USER_ID = "userId";
    public static final String KEY_DEPARTMENT_ID = "departmentId";
    public static final String KEY_BRANCH_ID = "branchId";
    public static final String KEY_START_DATE = "startDate";
    public static final String KEY_END_DATE = "endDate";
    public static final String KEY_MONTH = "month";
    public static final String KEY_YEAR = "year";
    public static final String KEY_QUERY = "query";
    public static final String KEY_DOCUMENT_TYPE = "documentType";
    public static final String KEY_ONLY_SUPERSEDED = "onlySuperseded";
    public static final String KEY_FOCUS_DOMAIN = "focusDomain";
    public static final String KEY_PERMISSION_MODULE = "permissionModule";

    public DomainContextRequest {
        attributes = attributes != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(attributes))
                : Map.of();
    }

    /**
     * Tự động chiếu (project) diễn biến hiện tại trên Board sang bộ khung cố định {@code requiredKeys} của Domain đích.
     * Ví dụ: từ khuôn {@code {userId, month, year}} của PAYROLL tự sinh {@code {userId, startDate, endDate}} cho ATTENDANCE,
     * hoặc ngược lại, rồi chỉ giữ lại đúng các khóa thuộc khuôn của Domain đích.
     */
    public DomainContextRequest projectForDomain(Set<String> requiredKeys, LocalDate today) {
        if (requiredKeys == null || requiredKeys.isEmpty()) {
            return this;
        }
        LocalDate refToday = today != null ? today : LocalDate.now();
        Map<String, Object> derived = new LinkedHashMap<>(attributes);

        // Chiều 1: Có (month, year) nhưng Domain đích cần (startDate, endDate)
        if ((requiredKeys.contains(KEY_START_DATE) || requiredKeys.contains(KEY_END_DATE))
                && (!derived.containsKey(KEY_START_DATE) || !derived.containsKey(KEY_END_DATE))) {
            Integer m = getInt(KEY_MONTH);
            Integer y = getInt(KEY_YEAR);
            if (m != null && y != null && m >= 1 && m <= 12 && y >= 2000 && y <= 2100) {
                YearMonth ym = YearMonth.of(y, m);
                LocalDate start = ym.atDay(1);
                LocalDate end = ym.equals(YearMonth.from(refToday)) ? refToday : ym.atEndOfMonth();
                derived.putIfAbsent(KEY_START_DATE, start);
                derived.putIfAbsent(KEY_END_DATE, end);
            }
        }

        // Chiều 2: Có startDate nhưng Domain đích cần (month, year)
        if ((requiredKeys.contains(KEY_MONTH) || requiredKeys.contains(KEY_YEAR))
                && (!derived.containsKey(KEY_MONTH) || !derived.containsKey(KEY_YEAR))) {
            LocalDate start = getDate(KEY_START_DATE);
            if (start != null) {
                derived.putIfAbsent(KEY_MONTH, start.getMonthValue());
                derived.putIfAbsent(KEY_YEAR, start.getYear());
            }
        }

        Map<String, Object> projected = new LinkedHashMap<>();
        for (String key : requiredKeys) {
            Object val = derived.get(key);
            if (val != null) {
                projected.put(key, val);
            }
        }
        return new DomainContextRequest(executionContext, projected);
    }

    public boolean satisfies(Set<String> requiredKeys) {
        if (requiredKeys == null || requiredKeys.isEmpty()) return true;
        for (String key : requiredKeys) {
            if (attributes.get(key) == null) return false;
        }
        return true;
    }

    public Long getLong(String key) {
        Object raw = attributes.get(key);
        if (raw == null) return null;
        if (raw instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (Exception e) {
            return null;
        }
    }

    public Integer getInt(String key) {
        Long val = getLong(key);
        return val != null ? val.intValue() : null;
    }

    public LocalDate getDate(String key) {
        Object raw = attributes.get(key);
        if (raw == null) return null;
        if (raw instanceof LocalDate ld) return ld;
        try {
            return LocalDate.parse(String.valueOf(raw).trim());
        } catch (Exception e) {
            return null;
        }
    }

    public String getString(String key) {
        Object raw = attributes.get(key);
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }

    public String cacheFingerprint(String domain) {
        TreeMap<String, String> sorted = new TreeMap<>();
        attributes.forEach((k, v) -> {
            if (k != null && v != null) {
                sorted.put(k, String.valueOf(v));
            }
        });
        return (domain != null ? domain.toUpperCase(Locale.ROOT) : "") + "|" + sorted;
    }
}
