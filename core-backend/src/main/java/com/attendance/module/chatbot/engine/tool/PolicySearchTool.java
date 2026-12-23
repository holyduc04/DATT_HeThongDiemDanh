package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.repository.PolicyRepository;
import com.attendance.module.system.service.PolicyService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    @Lazy
    @Autowired(required = false)
    private PolicyService policyService;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        return new ToolSpec(
                TOOL_NAME,
                "Tìm kiếm nội quy, quy chế, thông báo lịch nghỉ lễ/làm bù, sự kiện nội bộ và chính sách công ty từ kho văn bản (đã lọc theo quyền người dùng và tự loại bỏ thông báo hết hạn).",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "query", Map.of(
                                        "type", "string",
                                        "description", "Từ khóa hoặc mô tả quy định/thông báo cần tra cứu (vd: 'thời gian linh hoạt đầu giờ', 'lịch nghỉ lễ tháng 12')."
                                ),
                                "documentType", Map.of(
                                        "type", "string",
                                        "enum", List.of("POLICY", "ANNOUNCEMENT", "ALL"),
                                        "description", "Tùy chọn lọc loại văn bản: POLICY (quy chế/nội quy dài hạn), ANNOUNCEMENT (thông báo nghỉ lễ/làm bù/sự kiện), ALL (tìm cả hai, mặc định)."
                                )
                        ),
                        "required", List.of("query")
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (embeddingService == null) {
            return "NO_POLICY_MATCH: Dịch vụ tìm kiếm quy chế chưa khả dụng.";
        }
        Map<String, Object> safeArgs = arguments != null ? arguments : Map.of();
        String query = safeArgs.get("query") != null ? String.valueOf(safeArgs.get("query")).trim() : "";
        if (query.isBlank()) {
            return "NO_POLICY_MATCH: Thiếu từ khóa tìm kiếm quy chế.";
        }
        String requestedDocType = safeArgs.get("documentType") != null
                ? String.valueOf(safeArgs.get("documentType")).trim().toUpperCase()
                : "ALL";
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();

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

        List<PolicyEmbeddingService.ScoredChunk> chunks = "ALL".equals(requestedDocType)
                ? context.tryConsumePrefetchedPolicy(query)
                : null;
        if (chunks == null) {
            chunks = embeddingService.searchRelevantChunks(
                    query, searchPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
        }
        boolean usedSoftFallback = false;
        if (chunks == null || chunks.isEmpty()) {
            chunks = embeddingService.searchRelevantChunks(
                    query, searchPolicyIds, TOP_K, SOFT_FALLBACK_THRESHOLD);
            usedSoftFallback = chunks != null && !chunks.isEmpty();
        }
        if (chunks == null || chunks.isEmpty()) {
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
                blockBuilder.append("\n↳ [LỊCH SỬ SỬA ĐỔI / THAY THẾ CỦA QUY ĐỊNH NÀY]:");
                for (PolicyEmbeddingService.SupersededClauseRef hist : chunk.getSupersedesHistory()) {
                    Policy oldPolicy = policyMap.get(hist.getPolicyId());
                    String oldTitle = oldPolicy != null && oldPolicy.getTitle() != null
                            ? oldPolicy.getTitle()
                            : "Quy chế #" + hist.getPolicyId();
                    String oldEffective = (oldPolicy != null && oldPolicy.getEffectiveFrom() != null)
                            ? " (Hiệu lực từ " + oldPolicy.getEffectiveFrom().format(DATE_FMT) + ")"
                            : "";
                    String oldSec = hist.getSectionCode() != null ? hist.getSectionCode() : "Điều khoản cũ";
                    String oldClean = hist.getCleanContent() != null ? hist.getCleanContent().replace("\n", " ") : hist.getTitle();
                    blockBuilder.append(String.format("\n  - Thay thế cho: [%s%s - %s — ĐÃ HẾT HIỆU LỰC]: %s",
                            oldTitle, oldEffective, oldSec, oldClean));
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
        String liveHeader = buildLiveParametersHeader();
        String body = (liveHeader != null && !liveHeader.isBlank())
                ? liveHeader + "\n\n" + joined
                : joined;
        return usedSoftFallback
                ? CANDIDATE_MATCHES_HEADER + "\n\n" + body
                : body;
    }

    private String buildLiveParametersHeader() {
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
