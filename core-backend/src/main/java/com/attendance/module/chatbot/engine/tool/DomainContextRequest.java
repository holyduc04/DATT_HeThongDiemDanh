package com.attendance.module.chatbot.engine.tool;

import java.time.LocalDate;
import java.util.*;

/**
 * Yêu cầu ngữ cảnh mở hoàn toàn theo requirement của từng domain (không gắn cứng trường nghiệp vụ).
 * Mỗi {@link DomainContextContributor} tự đọc đúng key mình cần trong {@link #attributes()}.
 */
public record DomainContextRequest(
        ToolExecutionContext executionContext,
        Map<String, Object> attributes
) {
    public DomainContextRequest {
        attributes = attributes != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(attributes))
                : Map.of();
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
