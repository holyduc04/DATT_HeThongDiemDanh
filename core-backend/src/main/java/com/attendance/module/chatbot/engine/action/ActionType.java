package com.attendance.module.chatbot.engine.action;

/**
 * Danh mục các loại hành động được hỗ trợ trong hệ thống.
 */
public enum ActionType {
    CREATE_LEAVE_REQUEST("Tạo đơn xin nghỉ phép"),
    CREATE_ATTENDANCE_EXPLANATION("Tạo đơn giải trình chấm công"),
    CREATE_SHIFT_CHANGE_REQUEST("Tạo yêu cầu đổi ca làm việc"),
    CREATE_PAYROLL_ADJUSTMENT_REQUEST("Tạo đơn đề nghị điều chỉnh lương"),
    BOOK_APPOINTMENT_REQUEST("Đặt lịch hẹn làm việc"),
    ACTIVATE_POLICY_REQUEST("Kích hoạt quy chế có hiệu lực"),
    CANCEL_SUBMITTED_REQUEST("Thu hồi đơn đã gửi");

    private final String title;

    ActionType(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
