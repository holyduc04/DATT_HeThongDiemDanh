package com.attendance.module.chatbot.engine.graph;

import com.attendance.module.chatbot.engine.tool.DomainContextContributor;
import com.attendance.module.chatbot.engine.tool.DomainContextRequest;
import com.attendance.module.chatbot.engine.tool.PolicySearchTool;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

/**
 * Đóng góp ngữ cảnh Quy chế & Thông báo ({@code POLICY}) vào Đồ thị Nhân-Quả
 * bằng cách ủy quyền trực tiếp cho {@link PolicySearchTool} (không lặp logic đọc DB/RAG).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PolicyDomainContributor implements DomainContextContributor {

    public static final String DOMAIN = "POLICY";

    private final PolicySearchTool policySearchTool;
    private final ObjectMapper objectMapper;

    @Override
    public String domain() {
        return DOMAIN;
    }

    @Override
    public Set<String> requiredInputKeys() {
        return Set.of();
    }

    @Override
    public Set<String> enrichesDomains() {
        return Set.of("SCHEDULE", "LEAVE", "PAYROLL", "OVERVIEW");
    }

    @Override
    public int causalOrder() {
        return 15;
    }

    @Override
    public Optional<Map<String, Object>> contribute(DomainContextRequest request) {
        if (request.executionContext() == null) {
            return Optional.empty();
        }
        Integer month = request.getInt(DomainContextRequest.KEY_MONTH);
        Integer year = request.getInt(DomainContextRequest.KEY_YEAR);
        LocalDate start = request.getDate(DomainContextRequest.KEY_START_DATE);
        if ((month == null || year == null) && start != null) {
            month = start.getMonthValue();
            year = start.getYear();
        }
        String query = request.getString(DomainContextRequest.KEY_QUERY);
        String docType = request.getString(DomainContextRequest.KEY_DOCUMENT_TYPE);
        Object onlySuperseded = request.attributes().get(DomainContextRequest.KEY_ONLY_SUPERSEDED);

        // Chỉ đóng góp khi có ngữ cảnh kỳ (month/year) hoặc có từ khóa tra cứu chính sách
        if (month == null && year == null && query == null && !Boolean.TRUE.equals(onlySuperseded)) {
            return Optional.empty();
        }

        Map<String, Object> args = new LinkedHashMap<>();
        if (month != null) args.put("month", month);
        if (year != null) args.put("year", year);
        if (query != null) args.put("query", query);
        if (docType != null) args.put("documentType", docType);
        else if (query == null) args.put("documentType", "ANNOUNCEMENT");
        if (Boolean.TRUE.equals(onlySuperseded)) args.put("onlySuperseded", true);

        try {
            String raw = policySearchTool.execute(request.executionContext(), args);
            if (raw == null || raw.isBlank()) return Optional.empty();
            if (raw.trim().startsWith("{")) {
                Map<String, Object> parsed = objectMapper.readValue(raw, new TypeReference<>() {});
                Object count = parsed.get("matchedCount");
                if (count instanceof Number n && n.intValue() == 0 && parsed.get("supersededPolicies") == null) {
                    return Optional.empty();
                }
                // Rút gọn nội dung văn bản trong linkedContext để tránh nhồi hàng nghìn token full-text vào LLM
                Object policiesObj = parsed.get("policies");
                if (policiesObj instanceof List<?> list && !list.isEmpty()) {
                    List<Map<String, Object>> compact = new ArrayList<>();
                    for (Object item : list) {
                        if (!(item instanceof Map<?, ?> m)) continue;
                        Map<String, Object> row = new LinkedHashMap<>();
                        if (m.get("policyId") != null) row.put("policyId", m.get("policyId"));
                        if (m.get("title") != null) row.put("title", m.get("title"));
                        if (m.get("documentType") != null) row.put("documentType", m.get("documentType"));
                        if (m.get("category") != null) row.put("category", m.get("category"));
                        if (m.get("effectiveFrom") != null) row.put("effectiveFrom", m.get("effectiveFrom"));
                        if (m.get("currentlyEffective") != null) row.put("currentlyEffective", m.get("currentlyEffective"));
                        Object contentObj = m.get("content");
                        if (contentObj != null) {
                            String c = String.valueOf(contentObj).trim();
                            row.put("excerpt", c.length() > 260 ? c.substring(0, 260) + "..." : c);
                        }
                        compact.add(row);
                    }
                    parsed.put("policies", compact);
                }
                return Optional.of(parsed);
            }
            return Optional.of(Map.of("summary", raw));
        } catch (Exception e) {
            log.debug("[POLICY_CONTRIBUTOR] Bỏ qua lỗi đọc ngữ cảnh policy: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
