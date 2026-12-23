package com.attendance.module.leave.service.workday.rule;

import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.DayStateOutcome;
import com.attendance.module.leave.service.workday.DayStateRule;
import com.attendance.module.leave.service.workday.WorkdayResolutionContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Order(40)
public class ApprovedLeaveRule implements DayStateRule {
    @Override
    public Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx) {
        if (ctx.hasApprovedLeave()) {
            return Optional.of(new DayStateOutcome(DayState.APPROVED_LEAVE, "Nghỉ phép đã duyệt"));
        }
        return Optional.empty();
    }
}
