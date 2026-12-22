package com.attendance.module.leave.service.strategy;

import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.leave.service.EffectiveDayRuleService.ShiftEvaluation;

/**
 * Strategy Pattern (GoF) đánh giá công của 1 ca trong 1 ngày theo từng chế độ ngày.
 * Khi cần mở rộng chính sách ngày mới, chỉ cần thêm 1 {@code @Component} mới triển khai interface này
 * (Open/Closed Principle), không sửa đổi các chiến lược hiện có.
 */
public interface ShiftDayStrategy {

    boolean supports(EffectiveDayRule rule);

    ShiftEvaluation evaluate(ShiftDayEvaluationContext context);
}
