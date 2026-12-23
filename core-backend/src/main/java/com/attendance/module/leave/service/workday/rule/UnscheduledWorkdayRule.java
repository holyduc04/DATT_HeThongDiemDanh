package com.attendance.module.leave.service.workday.rule;

import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Ngày làm việc (đỉnh Stack là isWorkingDay=true) nhưng nhân sự chưa có ca phân công.
 * Giữ nguyên bản chất là ngày làm việc (isDayOff=false), tuyệt đối không đánh tráo thành ngày nghỉ.
 */
@Component
@Order(70)
public class UnscheduledWorkdayRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        if (ctx.rule() != null && ctx.rule().isWorkingDay() && !ctx.hasAssignedShift()) {
            String label = ctx.hasException()
                    ? "Ngày làm việc điều chỉnh (chưa phân ca)"
                    : "Ngày làm việc (chưa phân ca)";
            return Optional.of(new DayStateOutcome(DayState.UNSCHEDULED_WORKDAY, label));
        }
        return Optional.empty();
    }
}
