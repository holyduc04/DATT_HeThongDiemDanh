package com.attendance.module.leave.service.workday;

import com.attendance.enums.WorkScheduleMode;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;

import java.time.LocalDate;
import java.util.List;

/**
 * Ngữ cảnh bất biến cho 1 ngày của 1 nhân sự, làm đầu vào cho chuỗi {@link DayStateRule}.
 */
public record WorkdayResolutionContext(
        User user,
        LocalDate date,
        WorkScheduleMode workScheduleMode,
        EffectiveDayRule rule,
        List<UserShiftSchedule> assignedSchedules,
        Shift primaryShift,
        boolean hasRosterInPeriod,
        boolean hasApprovedLeave
) {
    public boolean hasException() {
        return rule != null && rule.exceptionId() != null;
    }

    public boolean hasAssignedShift() {
        return assignedSchedules != null && !assignedSchedules.isEmpty();
    }

    public String ruleTitle() {
        return (rule != null && rule.title() != null && !rule.title().isBlank())
                ? rule.title().trim()
                : null;
    }
}
