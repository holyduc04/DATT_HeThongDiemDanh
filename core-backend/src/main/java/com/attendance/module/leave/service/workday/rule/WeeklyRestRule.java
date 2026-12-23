package com.attendance.module.leave.service.workday.rule;

import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Order(80)
public class WeeklyRestRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        return Optional.of(new DayStateOutcome(DayState.WEEKLY_REST, "Ngày nghỉ cuối tuần"));
    }
}
