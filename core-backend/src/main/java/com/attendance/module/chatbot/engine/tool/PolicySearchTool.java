package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
    private static final int TOP_K = 3;
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired(required = false)
    private PolicyEmbeddingService embeddingService;

    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        return new ToolSpec(
                TOOL_NAME,
                "Tìm kiếm nội quy, quy chế, mức phạt đi muộn, phụ cấp, chế độ nghỉ phép từ kho văn bản quy chế công ty (đã lọc theo quyền người dùng).",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "query", Map.of(
                                        "type", "string",
                                        "description", "Từ khóa hoặc mô tả quy định cần tra cứu (vd: 'mức phạt đi muộn quá 15 phút', 'chế độ nghỉ phép năm')."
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

        List<PolicyEmbeddingService.ScoredChunk> chunks = context.tryConsumePrefetchedPolicy(query);
        if (chunks == null) {
            chunks = embeddingService.searchRelevantChunks(
                    query, context.getAuthorizedPolicyIds(), TOP_K, SIMILARITY_THRESHOLD);
        }
        boolean usedSoftFallback = false;
        if (chunks == null || chunks.isEmpty()) {
            chunks = embeddingService.searchRelevantChunks(
                    query, context.getAuthorizedPolicyIds(), TOP_K, SOFT_FALLBACK_THRESHOLD);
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

        Map<Long, Policy> policyMap = (policyRepository != null && !allInvolvedPolicyIds.isEmpty())
                ? policyRepository.findAllById(allInvolvedPolicyIds)
                        .stream().collect(Collectors.toMap(Policy::getId, p -> p))
                : Map.of();

        List<String> blocks = new ArrayList<>(chunks.size());
        List<ChatResponse.SourceItem> sources = new ArrayList<>(chunks.size());
        for (PolicyEmbeddingService.ScoredChunk chunk : chunks) {
            Policy policy = policyMap.get(chunk.getPolicyId());
            String title = policy != null && policy.getTitle() != null ? policy.getTitle() : "Quy chế #" + chunk.getPolicyId();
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

        if (!usedSoftFallback) {
            context.addPolicyChunks(blocks);
            context.addSources(sources);
        }
        String joined = String.join("\n\n", blocks);
        return usedSoftFallback
                ? CANDIDATE_MATCHES_HEADER + "\n\n" + joined
                : joined;
    }
}
