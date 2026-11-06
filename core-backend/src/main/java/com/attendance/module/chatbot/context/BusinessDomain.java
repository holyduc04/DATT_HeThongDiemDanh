package com.attendance.module.chatbot.context;

/**
 * 7 Domain nghiệp vụ cốt lõi của hệ thống Chấm công & Quản trị Nhân sự + GENERAL.
 */
public enum BusinessDomain {
    /**
     * Lịch làm việc & Ca kíp
     */
    SCHEDULE("Lịch làm việc & Ca kíp"),

    /**
     * Chấm công & Điểm danh
     */
    ATTENDANCE("Chấm công & Điểm danh"),

    /**
     * Nghỉ phép & Đơn từ
     */
    LEAVE("Nghỉ phép & Đơn từ"),

    /**
     * Nhân sự, Danh bạ công vụ & Phân quyền
     */
    AUTH("Nhân sự, Danh bạ công vụ & Phân quyền"),

    /**
     * Lương & Công chuẩn
     */
    PAYROLL("Lương & Công chuẩn"),

    /**
     * Đơn giải trình & Bổ sung công
     */
    ADJUSTMENT("Đơn giải trình & Bổ sung công"),

    /**
     * Quy chế & Chính sách chung (RAG)
     */
    SYSTEM("Quy chế & Chính sách chung"),

    /**
     * Trò chuyện tự do, ngoài lề
     */
    GENERAL("Trò chuyện tự do, ngoài lề");

    private final String description;

    BusinessDomain(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
