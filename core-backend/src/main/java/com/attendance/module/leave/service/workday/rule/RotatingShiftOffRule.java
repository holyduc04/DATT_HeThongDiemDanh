package com.attendance.module.leave.service.workday.rule;

import com.attendance.enums.WorkScheduleMode;
import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * CHỈ áp dụng cho nhân sự thuộc chế độ {@link WorkScheduleMode#ROTATING_ROSTER} (ca xoay)
 * khi kỳ làm việc đã được phát hành lịch phân ca nhưng ngày này không có ca.
 * Khối hành chính {@link WorkScheduleMode#STANDARD_FIXED} KHÔNG bao giờ rơi vào rule này.
 */
@Component
@Order(60)
public class RotatingShiftOffRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        if (ctx.workScheduleMode() == WorkScheduleMode.ROTATING_ROSTER
                && !ctx.hasAssignedShift()
                && ctx.hasRosterInPeriod()) {
            return Optional.of(new DayStateOutcome(DayState.ROTATING_SHIFT_OFF, "Nghỉ theo lịch ca xoay"));
        }
        return Optional.empty();
    }
}
