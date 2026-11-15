package com.attendance.module.chatbot.service.contract;

/**
 * Trạng thái sự thật tổng quát trả về từ tầng Core Engine cho mọi loại truy vấn.
 */
public enum FactOutcome {
    /** Dữ liệu đã được truy xuất và kiểm quyền hợp lệ. */
    RESOLVED,
    /** Truy vấn khớp nhiều hơn 1 thực thể công khai, cần làm rõ thêm. */
    AMBIGUOUS_CANDIDATES,
    /** Thiếu ngữ cảnh hoặc tham chiếu chủ thể để thực thi. */
    MISSING_CONTEXT,
    /** Không đủ quyền RBAC xem dữ liệu nhạy cảm; chỉ cung cấp thông tin công khai. */
    ACCESS_DENIED,
    /** Dữ liệu tổ chức hoặc phân công có mâu thuẫn cần xác minh. */
    DATA_CONFLICT,
    /** Chưa thỏa điều kiện tiên quyết nghiệp vụ (ví dụ: không có ca làm, chưa chốt kỳ lương). */
    PRECONDITION_UNMET,
    /** Đã kiểm quyền hợp lệ nhưng chưa có bản ghi phát sinh. */
    NO_DATA
}
