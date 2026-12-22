package com.attendance.module.leave.service.strategy;

import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.leave.service.EffectiveDayRuleService.ShiftEvaluation;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Chiến lược cho ngày nghỉ không tính vào mẫu số công chuẩn (ngày lễ, nghỉ hoán đổi, cuối tuần).
 * Công chuẩn = 0, công hưởng lương = 0; tăng ca (OT) được xử lý độc lập qua OvertimeSnapshotService.
 */
@Component
@Order(10)
public class DayOffShiftStrategy implements ShiftDayStrategy {

    @Override
    public boolean supports(EffectiveDayRule rule) {
        return rule == null || !rule.countsInNominalWorkdays();
    }

    @Override
    public ShiftEvaluation evaluate(ShiftDayEvaluationContext context) {
        return new ShiftEvaluation(0L, 0L, 0L, 0L, 0, 0, "DAY_OFF", "");
    }
}
