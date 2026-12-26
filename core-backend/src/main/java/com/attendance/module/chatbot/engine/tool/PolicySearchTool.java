package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry;
import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.repository.PolicyRepository;
import com.attendance.module.system.service.PolicyService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Tool #2: Tra cứu nội quy, quy chế, mức xử phạt, chính sách công ty bằng Vector RAG (đã lọc quyền).
 */
@Component
@RequiredArgsConstructor
public class PolicySearchTool implements ChatbotTool {

    public static final String TOOL_NAME = "search_policy";
    public static final double SIMILARITY_THRESHOLD = 0.55;
    public static final double SOFT_FALLBACK_THRESHOLD = 0.38;
    public static final String CANDIDATE_MATCHES_HEADER =
            "[CANDIDATE_MATCHES — Chỉ dùng nếu liên quan trực tiếp đến câu hỏi; nếu khác chủ đề hãy trả lời rõ hệ thống chưa có quy định.]";
    public static final int TOP_K = 5;
    private static final int MAX_CHUNKS_PER_POLICY = 2;
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired(required = false)
    private PolicyEmbeddingService embeddingService;

    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Autowired(required = false)
    private PolicyKnowledgeChunkRepository policyKnowledgeChunkRepository;

    @Lazy
    @Autowired(required = false)
    private PolicyService policyService;

    @Autowired(required = false)
    private GlobalFactsRegistry globalFactsRegistry;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public boolean exposeToChatAgent() {
        return false;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("query", Map.of(
                "type", "string",
                "description", "Từ khóa tìm kiếm điều khoản theo ngữ nghĩa (vd: 'đi muộn phạt bao nhiêu', 'hệ số OT'). Có thể bỏ trống khi liệt kê/thống kê văn bản theo month/year hoặc onlySuperseded."
        ));
        props.put("documentType", Map.of(
                "type", "string",
                "enum", List.of("POLICY", "ANNOUNCEMENT", "ALL"),
                "description", "Lọc loại văn bản: POLICY (quy chế/nội quy dài hạn), ANNOUNCEMENT (thông báo nghỉ lễ/làm bù/sự kiện), ALL (cả hai, mặc định)."
        ));
        props.put("month", Map.of(
                "type", "integer",
                "description", "Lọc danh mục văn bản/thông báo ban hành hoặc áp dụng cho tháng (1..12) trực tiếp từ DB — KHÔNG dùng RAG."
        ));
        props.put("year", Map.of(
                "type", "integer",
                "description", "Năm đi kèm month (vd 2026)."
        ));
        props.put("onlySuperseded", Map.of(
                "type", "boolean",
                "description", "Đặt true khi người dùng hỏi các văn bản/thông báo đã hết hiệu lực hoặc bị thay thế bởi thông báo khác."
        ));
        return new ToolSpec(
                TOOL_NAME,
                "Cổng duy nhất tra cứu Quy chế & Thông báo: hỗ trợ cả liệt kê/thống kê theo tháng, xem văn bản đã bị thay thế/hết hiệu lực (đọc thẳng DB khi có month/year/onlySuperseded hoặc query trống) lẫn tìm kiếm điều khoản theo chủ đề (RAG).",
                Map.of(
                        "type", "object",
                        "properties", props
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> safeArgs = arguments != null ? arguments : Map.of();
        String query = safeArgs.get("query") != null ? String.valueOf(safeArgs.get("query")).trim() : "";
        String requestedDocType = safeArgs.get("documentType") != null
                ? String.valueOf(safeArgs.get("documentType")).trim().toUpperCase(Locale.ROOT)
                : "ALL";
        Integer monthFilter = parsePositiveInt(safeArgs.get("month"));
        Integer yearFilter = parsePositiveInt(safeArgs.get("year"));
        boolean onlySuperseded = Boolean.TRUE.equals(safeArgs.get("onlySuperseded"))
                || "true".equalsIgnoreCase(String.valueOf(safeArgs.get("onlySuperseded")));
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
        if (monthFilter != null && yearFilter == null) {
            yearFilter = today.getYear();
        }

        // Nhánh đọc thẳng DB: thống kê/liệt kê theo tháng, xem văn bản bị thay thế, hoặc liệt kê toàn bộ danh mục
        if (policyRepository != null && (monthFilter != null || onlySuperseded || query.isBlank())) {
            return listPoliciesFromDb(context, requestedDocType, monthFilter, yearFilter, onlySuperseded);
        }

        if (embeddingService == null) {
            return "NO_POLICY_MATCH: Dịch vụ tìm kiếm quy chế chưa khả dụng.";
        }
        if (query.isBlank()) {
            return "NO_POLICY_MATCH: Thiếu từ khóa tìm kiếm quy chế.";
        }

        // Lọc phạm vi documentType và loại thông báo hết hạn TRƯỚC khi tìm TOP_K
        Collection<Long> searchPolicyIds = context.getAuthorizedPolicyIds();
        Map<Long, Policy> preloadedPolicies = Map.of();
        if (policyRepository != null && searchPolicyIds != null && !searchPolicyIds.isEmpty()) {
            preloadedPolicies = policyRepository.findAllById(searchPolicyIds)
                    .stream().collect(Collectors.toMap(Policy::getId, p -> p));
            Set<Long> filteredIds = new LinkedHashSet<>();
            for (Long pid : searchPolicyIds) {
                Policy p = preloadedPolicies.get(pid);
                if (p == null) {
                    filteredIds.add(pid);
                    continue;
                }
                PolicyDocumentType dt = p.getDocumentType() != null ? p.getDocumentType() : PolicyDocumentType.POLICY;
                if (dt == PolicyDocumentType.ANNOUNCEMENT
                        && p.getEffectiveTo() != null
                        && p.getEffectiveTo().isBefore(today)) {
                    continue;
                }
                if ("POLICY".equals(requestedDocType) && dt != PolicyDocumentType.POLICY) {
                    continue;
                }
                if ("ANNOUNCEMENT".equals(requestedDocType) && dt != PolicyDocumentType.ANNOUNCEMENT) {
                    continue;
                }
                filteredIds.add(pid);
            }
            searchPolicyIds = filteredIds;
        }
        if (searchPolicyIds == null || searchPolicyIds.isEmpty()) {
            return "NO_POLICY_MATCH: Không tìm thấy văn bản còn hiệu lực khớp với '" + query + "' theo bộ lọc đã chọn.";
        }

        List<PolicyEmbeddingService.ScoredChunk> chunks = embeddingService.searchRelevantChunks(
                query, searchPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
        boolean usedSoftFallback = false;
        if (chunks == null || chunks.isEmpty()) {
            chunks = embeddingService.searchRelevantChunks(
                    query, searchPolicyIds, TOP_K, SOFT_FALLBACK_THRESHOLD);
            usedSoftFallback = chunks != null && !chunks.isEmpty();
        }
        if (chunks == null || chunks.isEmpty()) {
            // Nếu văn bản PDF không chứa điều khoản khớp nhưng GlobalFactsRegistry có thông số cấu hình DB cho chủ đề này
            // (vd: tỷ lệ đóng BHXH/BHYT/BHTN, trần đóng BH, lương tối thiểu vùng, hệ số OT, hạn mức tạm ứng, ân hạn đi muộn)
            if (globalFactsRegistry != null && globalFactsRegistry.coversQueryTopic(query)) {
                String liveHeader = buildLiveParametersHeader(today);
                if (liveHeader != null && !liveHeader.isBlank()) {
                    context.addDatabaseFact(liveHeader);
                    return liveHeader + "\n\n(Ghi chú: Thông số trên trích trực tiếp từ bảng cấu hình quy chuẩn đang áp dụng trong hệ thống DB; không nằm trong tài liệu PDF quy chế nội bộ.)";
                }
            }
            return "NO_POLICY_MATCH: Không tìm thấy điều khoản quy chế nào khớp với '" + query + "' trong phạm vi quyền truy cập.";
        }

        java.util.Set<Long> allInvolvedPolicyIds = new java.util.LinkedHashSet<>();
        for (PolicyEmbeddingService.ScoredChunk chunk : chunks) {
            if (chunk.getPolicyId() != null) {
                allInvolvedPolicyIds.add(chunk.getPolicyId());
            }
            if (chunk.getSupersedesHistory() != null) {
                for (PolicyEmbeddingService.SupersededClauseRef hist : chunk.getSupersedesHistory()) {
                    if (hist != null && hist.getPolicyId() != null) {
                        allInvolvedPolicyIds.add(hist.getPolicyId());
                    }
                }
            }
        }

        Map<Long, Policy> policyMap = new java.util.HashMap<>(preloadedPolicies);
        List<Long> missingPolicyIds = allInvolvedPolicyIds.stream()
                .filter(id -> !policyMap.containsKey(id))
                .toList();
        if (policyRepository != null && !missingPolicyIds.isEmpty()) {
            policyRepository.findAllById(missingPolicyIds)
                    .forEach(p -> policyMap.put(p.getId(), p));
        }

        List<String> blocks = new ArrayList<>(chunks.size());
        List<ChatResponse.SourceItem> sources = new ArrayList<>(chunks.size());
        Map<Long, Integer> chunksPerPolicy = new java.util.HashMap<>();
        for (PolicyEmbeddingService.ScoredChunk chunk : chunks) {
            if (chunk.getPolicyId() != null) {
                int used = chunksPerPolicy.getOrDefault(chunk.getPolicyId(), 0);
                if (used >= MAX_CHUNKS_PER_POLICY) {
                    continue;
                }
                chunksPerPolicy.put(chunk.getPolicyId(), used + 1);
            }
            Policy policy = policyMap.get(chunk.getPolicyId());
            PolicyDocumentType docType = (policy != null && policy.getDocumentType() != null)
                    ? policy.getDocumentType()
                    : PolicyDocumentType.POLICY;
            // Tự động loại bỏ thông báo đã hết hạn
            if (docType == PolicyDocumentType.ANNOUNCEMENT
                    && policy != null
                    && policy.getEffectiveTo() != null
                    && policy.getEffectiveTo().isBefore(today)) {
                continue;
            }
            if ("POLICY".equals(requestedDocType) && docType != PolicyDocumentType.POLICY) {
                continue;
            }
            if ("ANNOUNCEMENT".equals(requestedDocType) && docType != PolicyDocumentType.ANNOUNCEMENT) {
                continue;
            }
            String typePrefix = docType == PolicyDocumentType.ANNOUNCEMENT ? "[Thông báo] " : "[Quy chế] ";
            String rawTitle = policy != null && policy.getTitle() != null ? policy.getTitle() : "Quy chế #" + chunk.getPolicyId();
            String title = typePrefix + rawTitle;
            String effective = (policy != null && policy.getEffectiveFrom() != null)
                    ? " (Hiệu lực từ " + policy.getEffectiveFrom().format(DATE_FMT) + ")"
                    : "";
            String section = chunk.getSectionCode() != null && !chunk.getSectionCode().isBlank()
                    ? chunk.getSectionCode()
                    : "Điều khoản";
            StringBuilder blockBuilder = new StringBuilder();
            blockBuilder.append(String.format("[%s%s - %s — ĐANG HIỆN HÀNH]\n%s", title, effective, section, chunk.getContent()));

            if (chunk.getSupersedesHistory() != null && !chunk.getSupersedesHistory().isEmpty()) {
                blockBuilder.append("\n↳ [ĐÃ BÃI BỎ VÀ THAY THẾ HOÀN TOÀN CÁC ĐIỀU KHOẢN CŨ — KHÔNG CÒN ÁP DỤNG]:");
                for (PolicyEmbeddingService.SupersededClauseRef hist : chunk.getSupersedesHistory()) {
                    Policy oldPolicy = policyMap.get(hist.getPolicyId());
                    String oldTitle = oldPolicy != null && oldPolicy.getTitle() != null
                            ? oldPolicy.getTitle()
                            : "Quy chế #" + hist.getPolicyId();
                    String oldEffective = (oldPolicy != null && oldPolicy.getEffectiveFrom() != null)
                            ? " (Hiệu lực từ " + oldPolicy.getEffectiveFrom().format(DATE_FMT) + ")"
                            : "";
                    String oldSec = hist.getSectionCode() != null ? hist.getSectionCode() : "Điều khoản cũ";
                    // Chỉ in metadata nguồn bị thay thế — KHÔNG nhồi nguyên văn mức phạt/số phút cũ vào context LLM (tránh Context Pollution IL-135)
                    blockBuilder.append(String.format("\n  - Đã bãi bỏ: [%s%s - %s — HẾT HIỆU LỰC]",
                            oldTitle, oldEffective, oldSec));
                }
            }

            blocks.add(blockBuilder.toString());
            sources.add(ChatResponse.SourceItem.builder()
                    .policyId(chunk.getPolicyId())
                    .policyTitle(title)
                    .sectionCode(section)
                    .sectionTitle(section)
                    .effectiveDate(policy != null && policy.getEffectiveFrom() != null ? policy.getEffectiveFrom().format(DATE_FMT) : null)
                    .score(chunk.getScore())
                    .build());
        }

        if (blocks.isEmpty()) {
            return "NO_POLICY_MATCH: Không tìm thấy văn bản còn hiệu lực khớp với '" + query + "' theo bộ lọc đã chọn.";
        }

        if (!usedSoftFallback) {
            context.addPolicyChunks(blocks);
            context.addSources(sources);
        }
        String joined = String.join("\n\n", blocks);
        String liveHeader = buildLiveParametersHeader(today);
        String body = (liveHeader != null && !liveHeader.isBlank())
                ? liveHeader + "\n\n" + joined
                : joined;
        return usedSoftFallback
                ? CANDIDATE_MATCHES_HEADER + "\n\n" + body
                : body;
    }

    private String listPoliciesFromDb(
            ToolExecutionContext context,
            String requestedDocType,
            Integer monthFilter,
            Integer yearFilter,
            boolean onlySuperseded) {
        Set<Long> authorizedPolicyIds = context.getAuthorizedPolicyIds();
        List<Policy> allActive = new ArrayList<>(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc());
        allActive.sort(Comparator
                .comparing(Policy::getEffectiveFrom, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Policy::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        Map<Long, Policy> policyById = new HashMap<>();
        for (Policy p : allActive) {
            if (p != null && p.getId() != null) {
                policyById.put(p.getId(), p);
            }
        }

        Map<Long, Set<String>> supersededByByPolicyId = new HashMap<>();
        Map<Long, Boolean> hasActiveChunkByPolicyId = new HashMap<>();
        if (policyKnowledgeChunkRepository != null) {
            List<PolicyKnowledgeChunk> allChunks = policyKnowledgeChunkRepository.findAll();
            Map<Long, PolicyKnowledgeChunk> chunkById = new HashMap<>();
            for (PolicyKnowledgeChunk c : allChunks) {
                if (c != null && c.getId() != null) {
                    chunkById.put(c.getId(), c);
                }
            }
            for (PolicyKnowledgeChunk c : allChunks) {
                if (c == null || c.getPolicy() == null || c.getPolicy().getId() == null) continue;
                Long pid = c.getPolicy().getId();
                if (Boolean.TRUE.equals(c.getIsActive()) && "ACTIVE".equalsIgnoreCase(c.getLifecycleStage())) {
                    hasActiveChunkByPolicyId.put(pid, true);
                } else if (c.getSupersededByChunkId() != null) {
                    PolicyKnowledgeChunk replacer = chunkById.get(c.getSupersededByChunkId());
                    if (replacer != null && replacer.getPolicy() != null && replacer.getPolicy().getId() != null) {
                        Policy repPolicy = policyById.getOrDefault(replacer.getPolicy().getId(), replacer.getPolicy());
                        String repLabel = repPolicy.getTitle() != null
                                ? repPolicy.getTitle() + " (ID=" + repPolicy.getId() + ")"
                                : "Văn bản #" + repPolicy.getId();
                        supersededByByPolicyId.computeIfAbsent(pid, k -> new LinkedHashSet<>()).add(repLabel);
                    }
                }
            }
        }

        List<Map<String, Object>> items = new ArrayList<>();
        int effectiveCount = 0;
        int supersededCount = 0;
        for (Policy p : allActive) {
            if (p == null || p.getId() == null) continue;
            if (authorizedPolicyIds != null && !authorizedPolicyIds.isEmpty() && !authorizedPolicyIds.contains(p.getId())) {
                continue;
            }
            PolicyDocumentType dt = p.getDocumentType() != null ? p.getDocumentType() : PolicyDocumentType.POLICY;
            if (!"ALL".equals(requestedDocType) && !dt.name().equalsIgnoreCase(requestedDocType)) {
                continue;
            }
            if (monthFilter != null && yearFilter != null && !matchesPolicyMonthYear(p, monthFilter, yearFilter)) {
                continue;
            }
            Set<String> replacers = supersededByByPolicyId.getOrDefault(p.getId(), Set.of());
            boolean currentlyEffective = Boolean.TRUE.equals(hasActiveChunkByPolicyId.get(p.getId())) || replacers.isEmpty();
            if (onlySuperseded && currentlyEffective) {
                continue;
            }
            if (currentlyEffective) {
                effectiveCount++;
            } else {
                supersededCount++;
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("policyId", p.getId());
            row.put("title", p.getTitle());
            row.put("documentType", dt.name());
            if (p.getCategory() != null) row.put("category", p.getCategory());
            if (p.getEffectiveFrom() != null) row.put("effectiveFrom", p.getEffectiveFrom().toString());
            if (p.getEffectiveTo() != null) row.put("effectiveTo", p.getEffectiveTo().toString());
            row.put("currentlyEffective", currentlyEffective);
            if (!currentlyEffective && !replacers.isEmpty()) {
                row.put("supersededBy", replacers);
            }
            if (p.getContent() != null && !p.getContent().isBlank()) {
                String content = p.getContent().trim();
                row.put("content", content.length() > 800 ? content.substring(0, 800) + "..." : content);
            }
            items.add(row);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", items.isEmpty() ? "EMPTY" : "OK");
        out.put("matchedCount", items.size());
        out.put("currentlyEffectiveCount", effectiveCount);
        out.put("supersededCount", supersededCount);
        if (monthFilter != null && yearFilter != null) {
            out.put("filterPeriod", String.format("%02d/%d", monthFilter, yearFilter));
        }
        out.put("policies", items);
        try {
            String json = objectMapper.writeValueAsString(out);
            context.addDatabaseFact(json);
            return json;
        } catch (Exception e) {
            return "NO_POLICY_MATCH: Lỗi xuất danh sách văn bản.";
        }
    }

    private boolean matchesPolicyMonthYear(Policy p, int month, int year) {
        if (p.getEffectiveFrom() != null
                && p.getEffectiveFrom().getMonthValue() == month
                && p.getEffectiveFrom().getYear() == year) {
            return true;
        }
        String title = p.getTitle() != null ? p.getTitle().toLowerCase(Locale.ROOT) : "";
        String mmYyyy = String.format("%02d/%d", month, year);
        String mYyyy = month + "/" + year;
        return title.contains(mmYyyy) || title.contains(mYyyy);
    }

    private Integer parsePositiveInt(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) {
            int v = n.intValue();
            return v > 0 ? v : null;
        }
        try {
            int v = Integer.parseInt(String.valueOf(raw).trim());
            return v > 0 ? v : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String buildLiveParametersHeader(LocalDate refDate) {
        if (globalFactsRegistry != null) {
            String unified = globalFactsRegistry.formatLiveParametersHeader(refDate);
            if (unified != null && !unified.isBlank()) {
                return unified;
            }
        }
        if (policyService == null) {
            return null;
        }
        try {
            PolicyDTO.LiveParametersResponse live = policyService.getLiveParameters();
            if (live == null) {
                return null;
            }
            StringBuilder sb = new StringBuilder("[THÔNG SỐ ĐANG ÁP DỤNG THỰC TẾ TRONG HỆ THỐNG]");
            if (live.getGracePeriodMinutes() != null) {
                sb.append("\n- Thời gian linh hoạt đầu giờ (ân hạn đi muộn): ").append(live.getGracePeriodMinutes()).append(" phút");
            }
            if (live.getStandardWorkHoursPerDay() != null) {
                sb.append("\n- Giờ làm chuẩn/ngày: ").append(live.getStandardWorkHoursPerDay()).append(" giờ");
            }
            if (live.getOtWeekdayRate() != null || live.getOtWeekendRate() != null || live.getOtHolidayRate() != null) {
                sb.append("\n- Hệ số tăng ca (OT) đang áp dụng:");
                if (live.getOtWeekdayRate() != null) {
                    sb.append(" Ngày thường x").append(live.getOtWeekdayRate());
                }
                if (live.getOtWeekendRate() != null) {
                    sb.append(" | Cuối tuần x").append(live.getOtWeekendRate());
                }
                if (live.getOtHolidayRate() != null) {
                    sb.append(" | Ngày lễ x").append(live.getOtHolidayRate());
                }
            }
            if (live.getAdvanceMaxPerRequest() != null || live.getAdvanceMaxPerMonth() != null) {
                sb.append("\n- Hạn mức tạm ứng tháng ").append(live.getMonth()).append("/").append(live.getYear()).append(":");
                if (live.getAdvanceMaxPerRequest() != null) {
                    sb.append(" tối đa ").append(live.getAdvanceMaxPerRequest()).append(" VNĐ/đơn");
                }
                if (live.getAdvanceMaxPerMonth() != null) {
                    sb.append(", tối đa ").append(live.getAdvanceMaxPerMonth()).append(" VNĐ/tháng");
                }
            }
            return sb.toString();
        } catch (Exception ignored) {
            return null;
        }
    }
}
