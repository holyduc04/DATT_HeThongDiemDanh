package com.attendance.module.workday.domain.model;

/**
 * Kết quả đánh giá thống nhất cho 1 ca làm việc.
 * Chỉ sử dụng đúng tập mã sẵn có của bảng công: RECORDED, APPROVED_LEAVE, ABSENT, UNRESOLVED, CONFLICT.
 */
public record WorkdayOutcome(
        String shiftStatus,
        boolean blocking,
        WorkdayResolutionAction resolutionAction,
        String note
) {
    public static WorkdayOutcome recorded(String note) {
        return new WorkdayOutcome("RECORDED", false, null, note);
    }

    public static WorkdayOutcome approvedLeave(String note) {
        return new WorkdayOutcome("APPROVED_LEAVE", false, null, note);
    }

    public static WorkdayOutcome absent(String note) {
        return new WorkdayOutcome("ABSENT", false, null, note);
    }

    public static WorkdayOutcome unresolved(WorkdayResolutionAction action, String note) {
        return new WorkdayOutcome("UNRESOLVED", true, action, note);
    }

    public static WorkdayOutcome conflict(String note) {
        return new WorkdayOutcome("CONFLICT", true, null, note);
    }
}
