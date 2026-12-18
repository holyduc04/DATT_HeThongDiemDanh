package com.attendance.module.chatbot.engine.action;

/**
 * Danh mục các loại hành động được hỗ trợ trong hệ thống.
 */
public enum ActionType {
    CREATE_LEAVE_REQUEST("Tạo đơn xin nghỉ phép"),
    CREATE_OVERTIME_REQUEST("Đăng ký làm thêm giờ (OT)"),
    CREATE_SHIFT_CHANGE_REQUEST("Tạo yêu cầu đổi ca làm việc"),
    CREATE_ATTENDANCE_EXPLANATION("Tạo đơn giải trình chấm công"),
    CREATE_SALARY_ADVANCE_REQUEST("Đề nghị tạm ứng lương"),
    CANCEL_SUBMITTED_REQUEST("Thu hồi đơn đã gửi"),
    UPDATE_OWN_CONTACT("Cập nhật thông tin liên hệ cá nhân"),
    CREATE_SUPPORT_HANDOFF("Chuyển yêu cầu hỗ trợ tới người phụ trách"),
    MANAGE_PROFILE_OR_SUPPORT("Cập nhật thông tin & Điều phối hỗ trợ");

    private final String title;

    ActionType(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
