package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.ConversationReplyComposer;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Tool #2: Tra cứu nội quy, quy chế, mức xử phạt, chính sách công ty bằng Vector RAG (đã lọc quyền).
 * Sử dụng cùng hàm format {@link ConversationReplyComposer#formatPolicyChunks} với luồng Offline.
 */
@Component
@RequiredArgsConstructor
public class PolicySearchTool implements ChatbotTool {

    public static final String TOOL_NAME = "search_policy";
    private static final double SIMILARITY_THRESHOLD = 0.55;
    private static final int TOP_K = 3;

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

        // [PERF] Ưu tiên lấy kết quả Speculative Prefetch đã chạy song song với LLM bước 1 (~0ms)
        List<PolicyEmbeddingService.ScoredChunk> chunks = context.tryConsumePrefetchedPolicy(query);
        if (chunks == null) {
            chunks = embeddingService.searchRelevantChunks(
                    query, context.getAuthorizedPolicyIds(), TOP_K, SIMILARITY_THRESHOLD);
        }
        if (chunks.isEmpty()) {
            return "NO_POLICY_MATCH: Không tìm thấy điều khoản quy chế nào khớp với '" + query + "' trong phạm vi quyền truy cập.";
        }

        Map<Long, Policy> policyMap = (policyRepository != null)
                ? policyRepository.findAllById(chunks.stream().map(PolicyEmbeddingService.ScoredChunk::getPolicyId).collect(Collectors.toSet()))
                        .stream().collect(Collectors.toMap(Policy::getId, p -> p))
                : Map.of();

        ConversationReplyComposer.FormattedPolicyResult formatted =
                ConversationReplyComposer.formatPolicyChunks(chunks, policyMap);
        context.addPolicyChunks(formatted.chunkBlocks());
        context.addSources(formatted.sources());
        return String.join("\n\n", formatted.chunkBlocks());
    }
}
