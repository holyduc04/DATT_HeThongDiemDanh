package com.attendance.module.chatbot.engine.context;

import lombok.Getter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Bản Nháp Hội Tụ 2 Nhịp ({@code TurnDraftBoard} — Structured Scratchpad / Blackboard Resolution Loop).
 * <p>
 * Quản lý tập các {@link DraftSlot} của một lượt hỏi đáp theo thứ tự câu hỏi gốc ({@code 0..N-1})
 * và điều phối vòng lặp hội tụ tối đa 2 nhịp:
 * <pre>
 * while (hasUnsealedSlots() &amp;&amp; pass &lt;= 2) {
 *     // Nhịp 1 (pass == 1): Nạp bằng chứng gốc + Chốt Kiểm Chứng 1 &amp; 2 + xét Fast Seal (~80% câu hỏi)
 *     // Nhịp 2 (pass == 2): Bồi phụ thuộc ngữ cảnh &amp; ActionRegistry trên RAM (&lt; 1ms) cho ~20% câu tình huống/chạm biên
 * }
 * </pre>
 */
@Getter
public class TurnDraftBoard {

    public static final int MAX_CONVERGENCE_PASSES = 2;

    private final String userMessage;
    private final InquiryResolutionMode resolutionMode;
    private final ConcurrentHashMap<String, DraftSlot> slotsById = new ConcurrentHashMap<>();
    private volatile int currentPass = 0;
    private volatile int executedPasses = 0;

    public TurnDraftBoard(String userMessage, InquiryResolutionMode resolutionMode) {
        this.userMessage = userMessage != null ? userMessage.trim() : "";
        this.resolutionMode = resolutionMode != null ? resolutionMode : InquiryResolutionMode.DIRECT_MODE;
    }

    /**
     * Mở một ô nháp mới ở trạng thái {@link SlotSealState#OPEN}.
     */
    public DraftSlot openSlot(
            String slotId,
            int orderIndex,
            DraftSlot.SlotDomainType domainType,
            String entityOrTopic,
            String rawQuery) {
        String key = (slotId != null && !slotId.isBlank()) ? slotId : "slot-" + orderIndex;
        DraftSlot slot = new DraftSlot(key, orderIndex, domainType, entityOrTopic, rawQuery);
        slotsById.put(key, slot);
        return slot;
    }

    public DraftSlot getSlot(String slotId) {
        return slotId != null ? slotsById.get(slotId) : null;
    }

    public List<DraftSlot> getOrderedSlots() {
        return slotsById.values().stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(DraftSlot::getOrderIndex))
                .toList();
    }

    public boolean hasUnsealedSlots() {
        return slotsById.values().stream()
                .anyMatch(s -> s != null && s.getSealState() != SlotSealState.SEALED);
    }

    public boolean allSlotsSealed() {
        return !slotsById.isEmpty()
                && slotsById.values().stream().allMatch(s -> s != null && s.getSealState() == SlotSealState.SEALED);
    }

    /**
     * Thực thi vòng lặp hội tụ tối đa 2 nhịp chuẩn tắc {@code while (hasUnsealedSlots() && pass <= 2)}
     * trên toàn bộ các ô nháp hiện có trên bảng.
     */
    public synchronized void runTwoPassConvergenceLoop(
            Consumer<DraftSlot> pass1PrimaryExecutor,
            Consumer<DraftSlot> pass2DependencyEnricher) {
        int pass = 1;
        while (hasUnsealedSlots() && pass <= MAX_CONVERGENCE_PASSES) {
            this.currentPass = pass;
            if (pass == 1) {
                for (DraftSlot slot : getOrderedSlots()) {
                    if (slot.getSealState() == SlotSealState.OPEN && pass1PrimaryExecutor != null) {
                        pass1PrimaryExecutor.accept(slot);
                    }
                    if (slot.getSealState() == SlotSealState.PRIMARY_FILLED) {
                        slot.tryFastSealAtPass1(this.resolutionMode);
                    }
                }
            } else {
                for (DraftSlot slot : getOrderedSlots()) {
                    if (slot.getSealState() != SlotSealState.SEALED) {
                        if (pass2DependencyEnricher != null) {
                            pass2DependencyEnricher.accept(slot);
                        }
                        if (slot.getSealState() != SlotSealState.SEALED) {
                            slot.sealAtPass2("CONVERGED_PASS_2");
                        }
                    }
                }
            }
            this.executedPasses = Math.max(this.executedPasses, pass);
            pass++;
        }
    }

    /**
     * Hội tụ một ô nháp đơn lẻ (dùng khi các Tool chạy song song trên Virtual Threads):
     * thực hiện kiểm tra Fast Seal ở Nhịp 1, và nếu ô chưa {@link SlotSealState#SEALED} thì chạy ngay Nhịp 2 trên RAM.
     */
    public void convergeSlot(DraftSlot slot, Consumer<DraftSlot> pass2DependencyEnricher) {
        if (slot == null) {
            return;
        }
        int pass = 1;
        while (slot.getSealState() != SlotSealState.SEALED && pass <= MAX_CONVERGENCE_PASSES) {
            this.currentPass = Math.max(this.currentPass, pass);
            if (pass == 1) {
                this.executedPasses = Math.max(this.executedPasses, 1);
                slot.tryFastSealAtPass1(this.resolutionMode);
            } else {
                this.executedPasses = Math.max(this.executedPasses, 2);
                if (pass2DependencyEnricher != null) {
                    pass2DependencyEnricher.accept(slot);
                }
                if (slot.getSealState() != SlotSealState.SEALED) {
                    slot.sealAtPass2("CONVERGED_PASS_2");
                }
            }
            pass++;
        }
    }

    /**
     * Chốt Kiểm Chứng 4 (Grounded Reasoning Gate):
     * Xác định lượt hỏi này có cần tổng hợp theo Grounded Reasoning 3 tầng hay được phép cắt non Single-Pass ở step 0.
     * <ul>
     *   <li>Nếu mọi ô đều thuộc {@code isSafetyBypass()} (chặn quyền RBAC / làm rõ / xung đột) -&gt; KHÔNG gọi LLM lượt 2 (Zero-Oracle).</li>
     *   <li>Nếu {@code resolutionMode == SITUATIONAL_MODE} hoặc có bất kỳ ô hợp lệ nào hội tụ ở Nhịp 2 / chạm trạng thái biên
     *       ({@code hitBoundaryState}) -&gt; trả {@code true} để Online Model tổng hợp theo Grounded Reasoning 3 tầng.</li>
     * </ul>
     */
    public boolean requiresGroundedReasoningSynthesis() {
        List<DraftSlot> ordered = getOrderedSlots();
        if (ordered.isEmpty()) {
            return resolutionMode == InquiryResolutionMode.SITUATIONAL_MODE;
        }
        boolean allSafetyBypass = ordered.stream().allMatch(DraftSlot::isSafetyBypass);
        if (allSafetyBypass) {
            return false;
        }
        if (resolutionMode == InquiryResolutionMode.SITUATIONAL_MODE) {
            return true;
        }
        return ordered.stream()
                .filter(s -> !s.isSafetyBypass())
                .anyMatch(s -> s.isHitBoundaryState() || s.getSealedAtPass() >= 2);
    }

    /**
     * Gom danh sách hướng dẫn hành động hỗ trợ (từ Nhịp 2) của các ô không bị chặn quyền.
     */
    public List<String> getCollectedActionGuidances() {
        List<String> guidances = new ArrayList<>();
        for (DraftSlot slot : getOrderedSlots()) {
            if (!slot.isSafetyBypass()
                    && slot.getActionSupportGuidance() != null
                    && !slot.getActionSupportGuidance().isBlank()
                    && !guidances.contains(slot.getActionSupportGuidance())) {
                guidances.add(slot.getActionSupportGuidance());
            }
        }
        return guidances;
    }
}
