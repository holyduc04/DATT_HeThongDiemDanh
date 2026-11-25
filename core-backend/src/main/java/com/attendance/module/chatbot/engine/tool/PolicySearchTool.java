package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.DraftSlot;
import com.attendance.module.chatbot.engine.context.SituationalContextResolver;
import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Tool #2: Tra cứu nội quy, quy chế, mức xử phạt, chính sách công ty bằng Vector RAG (đã lọc quyền).
 * Sử dụng cùng hàm format {@link ConversationReplyComposer#formatPolicyChunks} với luồng Offline
 * và tham gia Bản Nháp Hội Tụ 2 Nhịp ({@link com.attendance.module.chatbot.engine.context.TurnDraftBoard}).
 */
@Component
@RequiredArgsConstructor
public class PolicySearchTool implements ChatbotTool {

    public static final String TOOL_NAME = "search_policy";
    public static final double SIMILARITY_THRESHOLD = 0.55;
    public static final double SOFT_FALLBACK_THRESHOLD = 0.38;
    public static final String CANDIDATE_MATCHES_HEADER =
            "[CANDIDATE_MATCHES — Sử dụng các điều khoản dưới đây nếu liên quan trực tiếp hoặc suy luận áp dụng được cho tình huống người dùng hỏi; nếu hoàn toàn khác chủ đề thì trả lời rõ hệ thống chưa có quy định về vấn đề này.]";
    private static final int TOP_K = 3;

    @Autowired(required = false)
    private PolicyEmbeddingService embeddingService;

    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private SituationalContextResolver situationalContextResolver;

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

        ToolExecutionContext.CallMeta callMeta = context.currentCallMeta();
        DraftSlot slot = context.getDraftBoard().openSlot(
                callMeta.callId(),
                callMeta.orderIndex(),
                DraftSlot.SlotDomainType.POLICY_RAG,
                "POLICY",
                query
        );

        SituationalContextResolver resolver = resolveSituationalResolver(context);
        String effectiveUserMsg = (context.getUserMessage() != null && !context.getUserMessage().isBlank())
                ? context.getUserMessage()
                : query;
        boolean hasCarryOverCue = SituationalContextResolver.hasContextualCarryOverCue(query)
                || SituationalContextResolver.hasContextualCarryOverCue(effectiveUserMsg);
        boolean isSituational = SituationalContextResolver.isSituationalInquiry(query)
                || SituationalContextResolver.isSituationalInquiry(effectiveUserMsg);

        // [NHỊP 1: PRIMARY EVIDENCE] Ưu tiên kết quả Speculative Prefetch (~0ms), sau đó tìm ở ngưỡng chuẩn 0.55
        List<PolicyEmbeddingService.ScoredChunk> primaryChunks = context.tryConsumePrefetchedPolicy(query);
        if (primaryChunks == null) {
            primaryChunks = embeddingService.searchRelevantChunks(
                    query, context.getAuthorizedPolicyIds(), TOP_K, SIMILARITY_THRESHOLD);
        }
        if (primaryChunks == null) {
            primaryChunks = List.of();
        }

        AtomicReference<List<PolicyEmbeddingService.ScoredChunk>> activeChunksRef = new AtomicReference<>(primaryChunks);
        AtomicBoolean usedSoftFallbackRef = new AtomicBoolean(false);

        // Nếu không cần bồi ngữ cảnh Nhịp 2 và Nhịp 1 trả rỗng -> thử ngưỡng mềm 0.38 ngay ở Nhịp 1
        if (primaryChunks.isEmpty() && !hasCarryOverCue && !isSituational) {
            List<PolicyEmbeddingService.ScoredChunk> soft = embeddingService.searchRelevantChunks(
                    query, context.getAuthorizedPolicyIds(), TOP_K, SOFT_FALLBACK_THRESHOLD);
            if (soft != null && !soft.isEmpty()) {
                activeChunksRef.set(soft);
                usedSoftFallbackRef.set(true);
            }
        }

        ConversationReplyComposer.FormattedPolicyResult primaryFormatted = formatChunks(activeChunksRef.get());
        String primaryJoined = primaryFormatted.chunkBlocks().isEmpty()
                ? ""
                : (usedSoftFallbackRef.get()
                        ? CANDIDATE_MATCHES_HEADER + "\n\n" + String.join("\n\n", primaryFormatted.chunkBlocks())
                        : String.join("\n\n", primaryFormatted.chunkBlocks()));

        boolean needsContextualEnrichment = hasCarryOverCue || (primaryChunks.isEmpty() && isSituational);
        slot.fillPrimaryEvidence(
                activeChunksRef.get().isEmpty()
                        ? StructuredTemplateRenderer.BlockOutcome.EMPTY_RESULT
                        : StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                primaryJoined,
                null,
                false,
                isSituational ? SituationalContextResolver.SIGNAL_SITUATIONAL_POLICY : null,
                needsContextualEnrichment
        );

        // [VÒNG LẶP HỘI TỤ 2 NHỊP: FAST SEAL Ở NHỊP 1 HOẶC BỒI NGỮ CẢNH + ACTION REGISTRY Ở NHỊP 2]
        context.getDraftBoard().convergeSlot(slot, unsealedSlot -> {
            Long uid = context.getCurrentUser() != null ? context.getCurrentUser().getId() : null;
            var ctxRes = (conversationEntityMemory != null)
                    ? resolver.resolveContextualPolicyQuery(query, effectiveUserMsg, uid, conversationEntityMemory)
                    : resolver.resolveContextualPolicyQuery(query, effectiveUserMsg, uid);

            String supplementedText = null;
            if ((activeChunksRef.get().isEmpty() || hasCarryOverCue)
                    && !ctxRes.resolvedQuery().equalsIgnoreCase(query)) {
                List<PolicyEmbeddingService.ScoredChunk> ctxChunks = embeddingService.searchRelevantChunks(
                        ctxRes.resolvedQuery(), context.getAuthorizedPolicyIds(), TOP_K, SIMILARITY_THRESHOLD);
                boolean softUsed = false;
                if (ctxChunks == null || ctxChunks.isEmpty()) {
                    ctxChunks = embeddingService.searchRelevantChunks(
                            ctxRes.resolvedQuery(), context.getAuthorizedPolicyIds(), TOP_K, SOFT_FALLBACK_THRESHOLD);
                    softUsed = ctxChunks != null && !ctxChunks.isEmpty();
                }
                if (ctxChunks != null && !ctxChunks.isEmpty()) {
                    activeChunksRef.set(ctxChunks);
                    usedSoftFallbackRef.set(softUsed);
                    ConversationReplyComposer.FormattedPolicyResult ctxFormatted = formatChunks(ctxChunks);
                    supplementedText = softUsed
                            ? CANDIDATE_MATCHES_HEADER + "\n\n" + String.join("\n\n", ctxFormatted.chunkBlocks())
                            : String.join("\n\n", ctxFormatted.chunkBlocks());
                }
            }

            // Nếu sau khi tìm với query bồi ngữ cảnh vẫn rỗng, thử ngưỡng mềm 0.38 trên query gốc
            if (activeChunksRef.get().isEmpty()) {
                List<PolicyEmbeddingService.ScoredChunk> softOrig = embeddingService.searchRelevantChunks(
                        query, context.getAuthorizedPolicyIds(), TOP_K, SOFT_FALLBACK_THRESHOLD);
                if (softOrig != null && !softOrig.isEmpty()) {
                    activeChunksRef.set(softOrig);
                    usedSoftFallbackRef.set(true);
                    ConversationReplyComposer.FormattedPolicyResult softFormatted = formatChunks(softOrig);
                    supplementedText = CANDIDATE_MATCHES_HEADER + "\n\n" + String.join("\n\n", softFormatted.chunkBlocks());
                }
            }

            String evidenceForActionMatch = supplementedText != null ? supplementedText : unsealedSlot.getPrimaryEvidenceText();
            String slotFocusedText = (query != null && !query.isBlank() ? query : effectiveUserMsg) + " " + ctxRes.resolvedQuery();
            var actionSupport = resolver.resolveAuthorizedActionSupport(
                    context.getCurrentUser(),
                    "POLICY",
                    SituationalContextResolver.SIGNAL_SITUATIONAL_POLICY,
                    slotFocusedText,
                    evidenceForActionMatch
            );

            unsealedSlot.enrichAndSealAtPass2(
                    ctxRes.resolvedQuery(),
                    supplementedText,
                    actionSupport.matchedActionCodes(),
                    actionSupport.formattedGuidance(),
                    ctxRes.contextCarriedOver() ? "CONTEXTUAL_CARRY_OVER_PASS_2" : "SITUATIONAL_CONVERGED_PASS_2"
            );
        });

        List<PolicyEmbeddingService.ScoredChunk> finalChunks = activeChunksRef.get();
        if (finalChunks == null || finalChunks.isEmpty()) {
            String noMatchMsg = "NO_POLICY_MATCH: Không tìm thấy điều khoản quy chế nào khớp với '" + query + "' trong phạm vi quyền truy cập.";
            if (slot.getActionSupportGuidance() != null && !slot.getActionSupportGuidance().isBlank()) {
                return noMatchMsg + "\n\n" + slot.getActionSupportGuidance();
            }
            return noMatchMsg;
        }

        ConversationReplyComposer.FormattedPolicyResult finalFormatted = formatChunks(finalChunks);
        if (!usedSoftFallbackRef.get()) {
            context.addPolicyChunks(finalFormatted.chunkBlocks());
            context.addSources(finalFormatted.sources());
        }
        return slot.composeFinalSlotText();
    }

    private ConversationReplyComposer.FormattedPolicyResult formatChunks(List<PolicyEmbeddingService.ScoredChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return ConversationReplyComposer.FormattedPolicyResult.empty();
        }
        Map<Long, Policy> policyMap = (policyRepository != null)
                ? policyRepository.findAllById(chunks.stream().map(PolicyEmbeddingService.ScoredChunk::getPolicyId).collect(Collectors.toSet()))
                        .stream().collect(Collectors.toMap(Policy::getId, p -> p))
                : Map.of();
        return ConversationReplyComposer.formatPolicyChunks(chunks, policyMap);
    }

    private SituationalContextResolver resolveSituationalResolver(ToolExecutionContext context) {
        if (situationalContextResolver != null) {
            return situationalContextResolver;
        }
        if (context != null && context.getSituationalContextResolver() != null) {
            return context.getSituationalContextResolver();
        }
        return new SituationalContextResolver(conversationEntityMemory, null, null);
    }
}
