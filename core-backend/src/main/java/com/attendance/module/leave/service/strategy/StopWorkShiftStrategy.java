package com.attendance.module.leave.service.strategy;

import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.leave.service.EffectiveDayRuleService.ShiftEvaluation;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Chiến lược cho ngày ngừng việc hưởng lương (bão lũ, cúp điện, sự cố):
 * không yêu cầu chấm công, vẫn tính vào mẫu số công chuẩn và hưởng lương theo {@code excusePayRate}.
 */
@Component
@Order(20)
public class StopWorkShiftStrategy implements ShiftDayStrategy {

    @Override
    public boolean supports(EffectiveDayRule rule) {
        return rule != null && !rule.isWorkingDay() && rule.countsInNominalWorkdays();
    }

    @Override
    public ShiftEvaluation evaluate(ShiftDayEvaluationContext context) {
        EffectiveDayRule rule = context.rule();
        long base = rule.baseMinutes();
        long paid = context.ruleService().calculatePaidMinutes(rule, 0L);
        return new ShiftEvaluation(
                base,
                0L,
                paid,
                Math.max(0L, base - paid),
                0,
                0,
                "EXCUSED_STOP_WORK",
                context.ruleService().buildStopWorkNote(rule)
        );
    }
}
