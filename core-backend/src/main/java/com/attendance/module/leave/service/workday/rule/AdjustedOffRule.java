package com.attendance.module.leave.service.workday.rule;

import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Order(30)
public class AdjustedOffRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        if (ctx.rule() != null
                && !ctx.rule().isWorkingDay()
                && !ctx.rule().countsInNominalWorkdays()
                && ctx.hasException()) {
            String label = ctx.ruleTitle() != null ? ctx.ruleTitle() : "Ngày nghỉ điều chỉnh";
            return Optional.of(new DayStateOutcome(DayState.ADJUSTED_OFF, label));
        }
        return Optional.empty();
    }
}
