package com.attendance.module.leave.service.workday;

/**
 * 8 trạng thái ngày tường minh, phân tách tuyệt đối giữa:
 * - Ngày nghỉ theo quy tắc lịch (PUBLIC_HOLIDAY, STOP_WORK_EXCUSED, ADJUSTED_OFF, WEEKLY_REST)
 * - Ngày nghỉ phép đã duyệt (APPROVED_LEAVE)
 * - Ngày nghỉ xoay ca (ROTATING_SHIFT_OFF — chỉ dành cho ROTATING_ROSTER)
 * - Ngày làm việc đã phân ca (WORKDAY_ASSIGNED)
 * - Ngày làm việc chưa phân ca (UNSCHEDULED_WORKDAY — KHÔNG bao giờ đánh tráo thành ngày nghỉ)
 */
public enum DayState {
    PUBLIC_HOLIDAY("PUBLIC_HOLIDAY", true, true),
    STOP_WORK_EXCUSED("STOP_WORK_EXCUSED", true, false),
    ADJUSTED_OFF("SWAP_OFF", true, false),
    APPROVED_LEAVE("APPROVED_LEAVE", true, false),
    WORKDAY_ASSIGNED("ASSIGNED_WORKDAY", false, false),
    ROTATING_SHIFT_OFF("ROTATING_SHIFT_OFF", true, false),
    UNSCHEDULED_WORKDAY("UNSCHEDULED_WORKDAY", false, false),
    WEEKLY_REST("WEEKLY_REST", true, false);

    private final String apiStatus;
    private final boolean dayOff;
    private final boolean publicHoliday;

    DayState(String apiStatus, boolean dayOff, boolean publicHoliday) {
        this.apiStatus = apiStatus;
        this.dayOff = dayOff;
        this.publicHoliday = publicHoliday;
    }

    /** Mã trạng thái tương thích API/Frontend hiện hành. */
    public String apiStatus() {
        return apiStatus;
    }

    public boolean isDayOff() {
        return dayOff;
    }

    public boolean isPublicHoliday() {
        return publicHoliday;
    }
}
