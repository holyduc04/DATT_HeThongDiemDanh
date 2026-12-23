package com.attendance.module.leave.service.workday.rule;

import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

@Component
@Order(20)
public class StopWorkExcusedRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        if (ctx.rule() != null && !ctx.rule().isWorkingDay() && ctx.rule().countsInNominalWorkdays()) {
            int pct = ctx.rule().excusePayRate() != null
                    ? ctx.rule().excusePayRate().multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).intValue()
                    : 100;
            return Optional.of(new DayStateOutcome(
                    DayState.STOP_WORK_EXCUSED,
                    "Ngừng việc hưởng " + pct + "% lương"));
        }
        return Optional.empty();
    }
}
