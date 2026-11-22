package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import com.attendance.module.system.model.Policy;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nơi duy nhất lắp ghép và chuẩn hóa nội dung từ Core (CSDL trục dọc, Action State, Policy RAG)
 * thành {@link CanonicalTurnBundle}.
 * Dùng chung 100% giữa luồng Online (Tool Calling) và luồng Offline (In-System).
 */
public final class ConversationReplyComposer {
    private static final Pattern GREETING = Pattern.compile("^Chào [^\\n]+,\\s*\\n\\s*\\n");
    private static final Pattern DIRECTORY_HEADING = Pattern.compile("^Thông tin danh bạ công vụ của \\*\\*(.+?)\\*\\*:");
    private static final Pattern HELLO = Pattern.compile("(?iu)^(?:xin chào|chào|hello|hi|hey)(?:\\s+(?:bạn|bot))?[!?.\\s]*$");
    private static final Pattern THANKS = Pattern.compile("(?iu)^(?:cảm ơn|cám ơn|thanks|thank you|ok|được rồi|rõ rồi)(?:\\s+(?:bạn|nhé|nha))?[!?.\\s]*$");
    private static final DateTimeFormatter EFFECTIVE_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private ConversationReplyComposer() {
    }

    public record FormattedPolicyResult(
            List<String> chunkBlocks,
            List<ChatResponse.SourceItem> sources
    ) {
        public static FormattedPolicyResult empty() {
            return new FormattedPolicyResult(Collections.emptyList(), Collections.emptyList());
        }
    }

    static String socialReply(String message) {
        if (message == null) return null;
        if (HELLO.matcher(message).matches()) {
            return "Chào bạn! Mình có thể giúp tra cứu chấm công, quy chế hoặc thông tin công vụ. Bạn đang cần hỗ trợ việc gì?";
        }
        if (THANKS.matcher(message).matches()) {
            return "Không có gì. Khi cần tra cứu thêm, bạn cứ hỏi mình nhé.";
        }
        return null;
    }

    public static String compose(QueryPlanExecutor.ExecutionResult result) {
        if (result == null || result.renderedAnswer() == null || result.renderedAnswer().isBlank()) {
            return result != null ? result.renderedAnswer() : null;
        }

        String answer = GREETING.matcher(result.renderedAnswer().trim()).replaceFirst("");
        if (result.status() == QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT
                && result.plan() != null && result.plan().subjectPipeline() != null
                && result.plan().subjectPipeline().steps().contains(RelationOp.BRANCH_MANAGER)) {
            return "Mình đã tra chi nhánh bạn hỏi, nhưng người đang được gán phụ trách có chức danh "
                    + "không khớp với giám đốc chi nhánh. Vì vậy mình chưa thể xác nhận ai là giám đốc; "
                    + "thông tin tổ chức này cần được kiểm tra lại.";
        }
        if (result.status() == QueryPlanExecutor.ResolutionStatus.CLARIFICATION
                && answer.equals("Không xác định được quan hệ cần tra cứu từ câu hỏi này.")) {
            return "Mình chưa hiểu rõ người hoặc đơn vị bạn muốn nối tới trong câu này. "
                    + "Bạn nói rõ tên phòng ban hoặc chi nhánh và vai trò cần tìm giúp mình nhé?";
        }

        Matcher heading = DIRECTORY_HEADING.matcher(answer);
        if (heading.find()) {
            return heading.replaceFirst(Matcher.quoteReplacement(
                    "Mình tìm được thông tin công vụ của **" + heading.group(1) + "**:"));
        }
        return answer;
    }

    /**
     * Format chuẩn duy nhất cho danh sách chunk quy chế RAG + SourceItem.
     * Được gọi bởi cả PolicySearchTool (Online) và PolicyChatService (Offline).
     */
    public static FormattedPolicyResult formatPolicyChunks(
            List<PolicyEmbeddingService.ScoredChunk> chunks,
            Map<Long, Policy> policyMap) {
        if (chunks == null || chunks.isEmpty()) {
            return FormattedPolicyResult.empty();
        }
        Map<Long, Policy> safePolicyMap = policyMap != null ? policyMap : Collections.emptyMap();
        List<String> blocks = new ArrayList<>();
        List<ChatResponse.SourceItem> sources = new ArrayList<>();

        for (PolicyEmbeddingService.ScoredChunk chunk : chunks) {
            if (chunk == null) continue;
            Policy policy = safePolicyMap.get(chunk.getPolicyId());
            String title = policy != null && policy.getTitle() != null ? policy.getTitle() : "Quy chế nội bộ";
            String eff = (policy != null && policy.getEffectiveFrom() != null)
                    ? policy.getEffectiveFrom().format(EFFECTIVE_DATE_FMT)
                    : "Hiện hành";

            sources.add(ChatResponse.SourceItem.builder()
                    .policyId(chunk.getPolicyId())
                    .policyTitle(title)
                    .sectionCode(chunk.getSectionCode())
                    .sectionTitle(chunk.getTitle())
                    .attachmentUrl(policy != null ? policy.getAttachmentUrl() : null)
                    .attachmentName(policy != null ? policy.getAttachmentName() : null)
                    .effectiveDate(eff)
                    .score(chunk.getScore())
                    .build());

            String sectionLabel = (chunk.getTitle() != null && !chunk.getTitle().isBlank())
                    ? " | MỤC: " + chunk.getTitle().trim()
                    : "";
            String content = chunk.getContent() != null ? chunk.getContent().trim() : "";
            blocks.add(String.format("--- [VĂN BẢN: \"%s\" | HIỆU LỰC: %s%s] ---\n%s",
                    title, eff, sectionLabel, content));
        }

        return new FormattedPolicyResult(blocks, sources);
    }

    /**
     * Lắp ghép {@link CanonicalTurnBundle} chuẩn duy nhất từ 3 nguồn Core:
     * 1. databaseFactBlocks (sự thật CSDL đã kiểm quyền RBAC)
     * 2. actionEnvelope (trạng thái tác vụ / slot thiếu / ActionDraft)
     * 3. policyChunkBlocks + sources (quy chế RAG đã lọc visibility)
     */
    public static CanonicalTurnBundle buildCanonicalBundle(
            List<String> databaseFactBlocks,
            ActionStateEnvelope actionEnvelope,
            List<String> policyChunkBlocks,
            List<ChatResponse.SourceItem> sources,
            ChatResponse.ActionDraft explicitDraft,
            String contactAdvice) {

        List<String> cleanFacts = sanitizeBlocks(databaseFactBlocks);
        List<String> cleanPolicies = sanitizeBlocks(policyChunkBlocks);
        List<ChatResponse.SourceItem> cleanSources = sources != null ? List.copyOf(sources) : Collections.emptyList();

        ChatResponse.ActionDraft resolvedDraft = explicitDraft != null
                ? explicitDraft
                : (actionEnvelope != null ? actionEnvelope.draft() : null);

        String actionReply = (actionEnvelope != null && actionEnvelope.offlineFallbackText() != null
                && !actionEnvelope.offlineFallbackText().isBlank())
                ? actionEnvelope.offlineFallbackText().trim()
                : null;

        List<String> sections = new ArrayList<>();
        if (actionReply != null) {
            sections.add(actionReply);
        }
        sections.addAll(cleanFacts);
        if (!cleanPolicies.isEmpty()) {
            sections.add("Theo quy chế hiện hành của công ty:\n" + String.join("\n\n", cleanPolicies));
        }

        boolean hasContent = !sections.isEmpty() || resolvedDraft != null || !cleanSources.isEmpty();
        String canonicalReply = sections.isEmpty() ? null : String.join("\n\n", sections);

        return new CanonicalTurnBundle(
                cleanFacts,
                actionEnvelope,
                cleanPolicies,
                cleanSources,
                resolvedDraft,
                contactAdvice,
                canonicalReply,
                hasContent
        );
    }

    private static List<String> sanitizeBlocks(List<String> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return Collections.emptyList();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String b : blocks) {
            if (b != null && !b.isBlank()) {
                unique.add(b.trim());
            }
        }
        return new ArrayList<>(unique);
    }
}
