package com.attendance.module.chatbot.engine.context;

import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Một Ô Nháp có cấu trúc ({@code DraftSlot}) trên Bản Nháp Hội Tụ 2 Nhịp ({@link TurnDraftBoard}).
 * <p>
 * Mỗi ô đại diện cho 1 miền bằng chứng độc lập trong câu hỏi đơn hoặc câu ghép (Truy vấn CSDL trục dọc,
 * Tra cứu Quy chế Hybrid RAG, hoặc Máy trạng thái Tác vụ), chuyển trạng thái chặt chẽ theo vòng đời:
 * {@link SlotSealState#OPEN} -&gt; {@link SlotSealState#PRIMARY_FILLED} -&gt; {@link SlotSealState#SEALED}.
 */
@Getter
public class DraftSlot {

    public enum SlotDomainType {
        DATABASE_QUERY,
        POLICY_RAG,
        ACTION_LIFECYCLE
    }

    private final String slotId;
    private final int orderIndex;
    private final SlotDomainType domainType;
    private final String entityOrTopic;
    private final String rawQuery;

    private volatile SlotSealState sealState = SlotSealState.OPEN;
    private volatile int sealedAtPass = 0;
    private volatile String sealReason;

    // === Nhịp 1 (Pass 1 — Primary Evidence & Chốt Kiểm Chứng 1, 2) ===
    private volatile StructuredTemplateRenderer.BlockOutcome blockOutcome;
    private volatile String primaryEvidenceText;
    private volatile StructuredTemplateRenderer.RenderedBlock renderedBlock;
    private volatile boolean hitBoundaryState;
    private volatile String boundarySignalCode;
    private volatile boolean requiresContextualPolicyEnrichment;

    // === Nhịp 2 (Pass 2 — Bồi Phụ Thuộc Ngữ Cảnh & Hành Động / Chốt Kiểm Chứng 3) ===
    private volatile String resolvedContextualQuery;
    private volatile List<String> matchedActionCodes = Collections.emptyList();
    private volatile String actionSupportGuidance;

    public DraftSlot(
            String slotId,
            int orderIndex,
            SlotDomainType domainType,
            String entityOrTopic,
            String rawQuery) {
        this.slotId = slotId != null ? slotId : "slot-" + orderIndex;
        this.orderIndex = orderIndex;
        this.domainType = domainType != null ? domainType : SlotDomainType.DATABASE_QUERY;
        this.entityOrTopic = entityOrTopic != null ? entityOrTopic : "GENERAL";
        this.rawQuery = rawQuery != null ? rawQuery : "";
    }

    /**
     * Nhịp 1: Điền bằng chứng gốc sau khi qua Chốt Kiểm Chứng 1 (Thực thể/Thời gian) và Chốt Kiểm Chứng 2 (RBAC Gate).
     * Chuyển trạng thái từ {@link SlotSealState#OPEN} sang {@link SlotSealState#PRIMARY_FILLED}.
     */
    public synchronized void fillPrimaryEvidence(
            StructuredTemplateRenderer.BlockOutcome outcome,
            String evidenceText,
            StructuredTemplateRenderer.RenderedBlock block,
            boolean hitBoundary,
            String boundaryCode,
            boolean needsContextualPolicy) {
        this.blockOutcome = outcome != null ? outcome : StructuredTemplateRenderer.BlockOutcome.HAS_DATA;
        this.primaryEvidenceText = evidenceText != null ? evidenceText.trim() : "";
        this.renderedBlock = block;
        this.hitBoundaryState = hitBoundary;
        this.boundarySignalCode = boundaryCode;
        this.requiresContextualPolicyEnrichment = needsContextualPolicy;
        if (this.sealState == SlotSealState.OPEN) {
            this.sealState = SlotSealState.PRIMARY_FILLED;
        }
    }

    public boolean isSafetyBypass() {
        return blockOutcome != null && blockOutcome.isSafetyBypass();
    }

    /**
     * Kiểm tra điều kiện Khóa sổ sớm ({@code Fast Seal}) ngay sau Nhịp 1:
     * <ul>
     *   <li>Ô thuộc diện {@code isSafetyBypass} ({@code UNAUTHORIZED_FULL}, {@code CLARIFICATION}, {@code DATA_CONFLICT})
     *       -&gt; BẮT BUỘC khóa sổ ngay ở Nhịp 1 (Chốt Kiểm Chứng 2: tuyệt đối không bồi thêm ở Nhịp 2).</li>
     *   <li>Ô thuộc {@code ACTION_LIFECYCLE} đang điều phối máy trạng thái đơn -&gt; khóa sổ ngay ở Nhịp 1.</li>
     *   <li>Câu hỏi tra cứu thẳng {@link InquiryResolutionMode#DIRECT_MODE} không chạm trạng thái biên
     *       ({@code !hitBoundaryState}) và không cần bồi ngữ cảnh quy chế ({@code !requiresContextualPolicyEnrichment})
     *       -&gt; khóa sổ ngay ở Nhịp 1 để giữ tốc độ Single-Pass.</li>
     * </ul>
     */
    public boolean canFastSealAtPass1(InquiryResolutionMode boardMode) {
        if (isSafetyBypass()) {
            return true;
        }
        if (domainType == SlotDomainType.ACTION_LIFECYCLE) {
            return true;
        }
        InquiryResolutionMode effectiveMode = boardMode != null ? boardMode : InquiryResolutionMode.DIRECT_MODE;
        if (domainType == SlotDomainType.DATABASE_QUERY) {
            return !hitBoundaryState;
        }
        return effectiveMode == InquiryResolutionMode.DIRECT_MODE
                && !hitBoundaryState
                && !requiresContextualPolicyEnrichment;
    }

    /**
     * Thực hiện Khóa sổ sớm ở Nhịp 1 nếu thỏa điều kiện {@link #canFastSealAtPass1(InquiryResolutionMode)}.
     *
     * @return {@code true} nếu ô đã được đóng dấu {@link SlotSealState#SEALED} ngay tại Nhịp 1;
     *         {@code false} nếu ô cần chuyển sang Nhịp 2 để bồi phụ thuộc ngữ cảnh / hành động.
     */
    public synchronized boolean tryFastSealAtPass1(InquiryResolutionMode boardMode) {
        if (sealState == SlotSealState.SEALED) {
            return true;
        }
        if (sealState != SlotSealState.PRIMARY_FILLED) {
            return false;
        }
        if (canFastSealAtPass1(boardMode)) {
            this.sealState = SlotSealState.SEALED;
            this.sealedAtPass = 1;
            if (isSafetyBypass()) {
                this.sealReason = "SAFETY_BYPASS_FAST_SEAL_PASS_1";
            } else if (domainType == SlotDomainType.ACTION_LIFECYCLE) {
                this.sealReason = "ACTION_LIFECYCLE_FAST_SEAL_PASS_1";
            } else {
                this.sealReason = "DIRECT_FAST_SEAL_PASS_1";
            }
            return true;
        }
        return false;
    }

    /**
     * Nhịp 2: Bồi phụ thuộc ngữ cảnh (lột vỏ giả định + nối chủ đề lượt trước từ {@link ConversationEntityMemory})
     * và phụ thuộc hành động (tra động {@code ActionRegistry.getAuthorizedContracts}) rồi đóng dấu {@link SlotSealState#SEALED}.
     */
    public synchronized void enrichAndSealAtPass2(
            String contextualQuery,
            String supplementedPrimaryEvidence,
            List<String> actionCodes,
            String actionGuidance,
            String reason) {
        if (isSafetyBypass()) {
            // Chốt an toàn: ô bị chặn quyền hoặc nhập nhằng không bao giờ nhận dữ liệu bồi Nhịp 2
            this.sealState = SlotSealState.SEALED;
            if (this.sealedAtPass == 0) {
                this.sealedAtPass = 1;
            }
            if (this.sealReason == null) {
                this.sealReason = "SAFETY_BYPASS_FAST_SEAL_PASS_1";
            }
            return;
        }
        if (contextualQuery != null && !contextualQuery.isBlank()) {
            this.resolvedContextualQuery = contextualQuery.trim();
        }
        if (supplementedPrimaryEvidence != null && !supplementedPrimaryEvidence.isBlank()) {
            this.primaryEvidenceText = supplementedPrimaryEvidence.trim();
            if (this.blockOutcome == StructuredTemplateRenderer.BlockOutcome.EMPTY_RESULT) {
                this.blockOutcome = StructuredTemplateRenderer.BlockOutcome.HAS_DATA;
            }
        }
        if (actionCodes != null && !actionCodes.isEmpty()) {
            this.matchedActionCodes = List.copyOf(new ArrayList<>(actionCodes));
        }
        if (actionGuidance != null && !actionGuidance.isBlank()) {
            this.actionSupportGuidance = actionGuidance.trim();
            if (this.renderedBlock != null) {
                String currentBody = this.renderedBlock.bodyText() != null ? this.renderedBlock.bodyText().trim() : "";
                if (!currentBody.contains(this.actionSupportGuidance)) {
                    String enrichedBody = currentBody.isEmpty()
                            ? this.actionSupportGuidance
                            : currentBody + "\n\n" + this.actionSupportGuidance;
                    this.renderedBlock = new StructuredTemplateRenderer.RenderedBlock(
                            this.renderedBlock.callId(),
                            this.renderedBlock.orderIndex(),
                            this.renderedBlock.entityType(),
                            this.renderedBlock.outcome(),
                            enrichedBody,
                            this.renderedBlock.outroText(),
                            this.renderedBlock.templateSpec()
                    );
                }
            }
        }
        this.sealState = SlotSealState.SEALED;
        this.sealedAtPass = 2;
        this.sealReason = (reason != null && !reason.isBlank()) ? reason : "SITUATIONAL_CONVERGED_PASS_2";
    }

    /**
     * Đóng dấu khóa sổ ở Nhịp 2 khi không có phụ thuộc phát sinh thêm.
     */
    public synchronized void sealAtPass2(String reason) {
        if (this.sealState != SlotSealState.SEALED) {
            this.sealState = SlotSealState.SEALED;
            this.sealedAtPass = 2;
            this.sealReason = (reason != null && !reason.isBlank()) ? reason : "CONVERGED_PASS_2";
        }
    }

    /**
     * Kết xuất văn bản hoàn chỉnh của Ô Nháp sau khi đã {@link SlotSealState#SEALED}.
     */
    public String composeFinalSlotText() {
        String base = primaryEvidenceText != null ? primaryEvidenceText.trim() : "";
        if (isSafetyBypass() || actionSupportGuidance == null || actionSupportGuidance.isBlank()) {
            return base;
        }
        if (base.contains(actionSupportGuidance)) {
            return base;
        }
        return base.isEmpty() ? actionSupportGuidance : base + "\n\n" + actionSupportGuidance;
    }
}
