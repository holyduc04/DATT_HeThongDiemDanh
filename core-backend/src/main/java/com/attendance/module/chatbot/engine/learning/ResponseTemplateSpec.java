package com.attendance.module.chatbot.engine.learning;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Đặc tả khuôn mẫu câu trả lời do Online Model sinh sẵn ngay trong 1 lượt phân tích duy nhất,
 * tách rõ 2 nhánh: {@link HasDataTemplate} (có dữ liệu) và {@link NoDataTemplate} (không có dữ liệu),
 * giúp {@code sys} điền dữ kiện thật sau RBAC mà không cần gọi LLM lượt 2, đồng thời lưu từng mảnh ý để Offline tự học.
 */
public record ResponseTemplateSpec(
        HasDataTemplate hasDataTemplate,
        NoDataTemplate noDataTemplate
) {
    public record HasDataTemplate(
            String intro,
            Map<String, String> clauses,
            String itemClause,
            String outro
    ) {
        public HasDataTemplate {
            clauses = clauses != null ? Collections.unmodifiableMap(new LinkedHashMap<>(clauses)) : Collections.emptyMap();
        }

        public boolean isUsable() {
            return (intro != null && !intro.isBlank())
                    || !clauses.isEmpty()
                    || (itemClause != null && !itemClause.isBlank());
        }
    }

    public record NoDataTemplate(
            String emptyText,
            String suggestion
    ) {
        public boolean isUsable() {
            return emptyText != null && !emptyText.isBlank();
        }
    }

    public boolean hasUsableTemplates() {
        return (hasDataTemplate != null && hasDataTemplate.isUsable())
                || (noDataTemplate != null && noDataTemplate.isUsable());
    }

    public static Optional<ResponseTemplateSpec> fromObject(Object raw) {
        if (!(raw instanceof Map<?, ?> map) || map.isEmpty()) {
            return Optional.empty();
        }
        HasDataTemplate hasData = parseHasData(map.get("hasDataTemplate"));
        // Hỗ trợ cả cấu trúc phẳng nếu model truyền trực tiếp intro/clauses/emptyText ở root của responseTemplate
        if (hasData == null && (map.containsKey("intro") || map.containsKey("clauses") || map.containsKey("itemClause"))) {
            hasData = parseHasData(map);
        }
        NoDataTemplate noData = parseNoData(map.get("noDataTemplate"));
        if (noData == null && (map.containsKey("emptyText") || map.containsKey("suggestion"))) {
            noData = parseNoData(map);
        }
        ResponseTemplateSpec spec = new ResponseTemplateSpec(hasData, noData);
        return spec.hasUsableTemplates() ? Optional.of(spec) : Optional.empty();
    }

    private static HasDataTemplate parseHasData(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) {
            return null;
        }
        String intro = asTrimmedString(m.get("intro"));
        String itemClause = asTrimmedString(m.get("itemClause"));
        String outro = asTrimmedString(m.get("outro"));
        Map<String, String> clauses = new LinkedHashMap<>();
        if (m.get("clauses") instanceof Map<?, ?> rawClauses) {
            for (Map.Entry<?, ?> entry : rawClauses.entrySet()) {
                String k = asTrimmedString(entry.getKey());
                String v = asTrimmedString(entry.getValue());
                if (k != null && v != null) {
                    clauses.put(k, v);
                }
            }
        }
        HasDataTemplate h = new HasDataTemplate(intro, clauses, itemClause, outro);
        return h.isUsable() ? h : null;
    }

    private static NoDataTemplate parseNoData(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) {
            return null;
        }
        String emptyText = asTrimmedString(m.get("emptyText"));
        String suggestion = asTrimmedString(m.get("suggestion"));
        NoDataTemplate n = new NoDataTemplate(emptyText, suggestion);
        return n.isUsable() ? n : null;
    }

    private static String asTrimmedString(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value).trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
    }
}
