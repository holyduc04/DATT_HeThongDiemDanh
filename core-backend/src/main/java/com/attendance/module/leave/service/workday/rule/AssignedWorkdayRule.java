package com.attendance.module.leave.service.workday.rule;

import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Order(50)
public class AssignedWorkdayRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        if (ctx.rule() != null && ctx.rule().isWorkingDay() && ctx.hasAssignedShift()) {
            String label = ctx.hasException() ? "Ngày làm việc điều chỉnh" : "Ngày làm việc";
            return Optional.of(new DayStateOutcome(DayState.WORKDAY_ASSIGNED, label));
        }
        return Optional.empty();
    }
}
