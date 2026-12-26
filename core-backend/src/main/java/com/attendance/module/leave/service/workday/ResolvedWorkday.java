package com.attendance.module.leave.service.workday;

import com.attendance.enums.WorkScheduleMode;
import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;

import java.time.LocalDate;
import java.util.List;

/**
 * Đối tượng kết quả duy nhất, bất biến mô tả hoàn chỉnh 1 ngày của 1 nhân sự.
 * Dùng chung cho Web (/schedules/my-calendar), Chatbot (query_schedule), Đơn nghỉ phép (AnnualLeaveService) và Bảng công.
 */
public record ResolvedWorkday(
        LocalDate date,
        DayState dayState,
        WorkScheduleMode workScheduleMode,
        boolean isDayOff,
        boolean isWorkingDay,
        boolean isPublicHoliday,
        boolean hasExceptionOverride,
        boolean countsInNominalWorkdays,
        String displayLabel,
        String ruleTitle,
        String note,
        EffectiveDayRule rule,
        List<UserShiftSchedule> assignedSchedules,
        Shift primaryShift,
        boolean hasApprovedLeave,
        List<String> overriddenRules,
        List<ResolvedShift> effectiveShifts
) {
    public ResolvedWorkday(
            LocalDate date,
            DayState dayState,
            WorkScheduleMode workScheduleMode,
            boolean isDayOff,
            boolean isWorkingDay,
            boolean isPublicHoliday,
            boolean hasExceptionOverride,
            boolean countsInNominalWorkdays,
            String displayLabel,
            String ruleTitle,
            String note,
            EffectiveDayRule rule,
            List<UserShiftSchedule> assignedSchedules,
            Shift primaryShift,
            boolean hasApprovedLeave,
            List<String> overriddenRules
    ) {
        this(date, dayState, workScheduleMode, isDayOff, isWorkingDay, isPublicHoliday,
                hasExceptionOverride, countsInNominalWorkdays, displayLabel, ruleTitle, note,
                rule, assignedSchedules, primaryShift, hasApprovedLeave, overriddenRules, List.of());
    }

    public ResolvedWorkday(
            LocalDate date,
            DayState dayState,
            WorkScheduleMode workScheduleMode,
            boolean isDayOff,
            boolean isWorkingDay,
            boolean isPublicHoliday,
            boolean hasExceptionOverride,
            boolean countsInNominalWorkdays,
            String displayLabel,
            String ruleTitle,
            String note,
            EffectiveDayRule rule,
            List<UserShiftSchedule> assignedSchedules,
            Shift primaryShift,
            boolean hasApprovedLeave
    ) {
        this(date, dayState, workScheduleMode, isDayOff, isWorkingDay, isPublicHoliday,
                hasExceptionOverride, countsInNominalWorkdays, displayLabel, ruleTitle, note,
                rule, assignedSchedules, primaryShift, hasApprovedLeave, List.of(), List.of());
    }

    public String apiStatus() {
        return dayState.apiStatus();
    }

    public boolean hasAssignedShift() {
        return assignedSchedules != null && !assignedSchedules.isEmpty();
    }

    public boolean hasApprovedOvertime() {
        return effectiveShifts != null && effectiveShifts.stream().anyMatch(ResolvedShift::isOvertime);
    }
}
