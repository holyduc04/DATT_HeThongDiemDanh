package com.attendance.module.leave.service.workday.rule;

import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Order(10)
public class PublicHolidayRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        if (ctx.rule() != null
                && !ctx.rule().isWorkingDay()
                && "HOLIDAY".equalsIgnoreCase(ctx.rule().otDayType())) {
            return Optional.of(new DayStateOutcome(DayState.PUBLIC_HOLIDAY, "Ngày nghỉ lễ hưởng nguyên lương"));
        }
        return Optional.empty();
    }
}
