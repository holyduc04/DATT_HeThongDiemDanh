package com.attendance.module.chatbot.engine.context;

/**
 * Vòng đời khóa sổ của từng Ô Nháp ({@link DraftSlot}) trên Bản Nháp Hội Tụ 2 Nhịp ({@link TurnDraftBoard}):
 * <ul>
 *   <li>{@link #OPEN}: Ô nháp vừa mở, chưa nạp bằng chứng gốc từ động cơ chuyên sâu.</li>
 *   <li>{@link #PRIMARY_FILLED}: Đã nạp bằng chứng gốc ở Nhịp 1 (QueryPlanExecutor / PolicyEmbeddingService / ActionLifecycle),
 *       đã qua Chốt Kiểm Chứng 1 (định vị thực thể) &amp; Chốt Kiểm Chứng 2 (Zero-Oracle RBAC Gate trước kiểm rỗng),
 *       đang chờ xét khóa sổ sớm (Fast Seal) hoặc chuyển sang Nhịp 2 bồi phụ thuộc.</li>
 *   <li>{@link #SEALED}: Đã đóng dấu hoàn tất 100%, sẵn sàng cho bước lắp ghép hoặc tổng hợp Grounded Reasoning 3 tầng.</li>
 * </ul>
 */
public enum SlotSealState {
    OPEN,
    PRIMARY_FILLED,
    SEALED
}
