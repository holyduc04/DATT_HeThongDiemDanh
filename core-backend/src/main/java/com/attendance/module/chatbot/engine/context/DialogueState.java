package com.attendance.module.chatbot.engine.context;

/**
 * Các trạng thái chuẩn tắc của Máy trạng thái Đối thoại (Dialogue State Machine).
 */
public enum DialogueState {
    /** Trạng thái rỗi, chưa có phiên tác vụ đang hoạt động. */
    IDLE,
    /** Đã xác định tác vụ nhưng đang thiếu các Slot bắt buộc, cần hỏi bổ sung. */
    COLLECTING_SLOTS,
    /** Đã đủ Slot, đã thẩm định CSDL xong và trình bày thẻ ActionDraft chờ người dùng xác nhận. */
    DRAFT_PROPOSED,
    /** Người dùng đã xác nhận và đẩy vào tiến trình thực thi. */
    EXECUTING,
    /** Đã hoàn tất thực thi tác vụ. */
    COMPLETED
}
