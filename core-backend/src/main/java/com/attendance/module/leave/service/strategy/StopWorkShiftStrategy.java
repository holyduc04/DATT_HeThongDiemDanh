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
        long stopWorkPaid = context.ruleService().calculatePaidMinutes(rule, 0L);

        // Nếu chính sách ngừng việc KHÔNG miễn trừ phép năm (exemptAnnualLeave=false) và nhân viên
        // đã có đơn phép hưởng 100% cao hơn mức ngừng việc (VD 70%), giữ nguyên quyền lợi 100% của đơn phép.
        String leavePayType = context.leavePayType();
        if (!rule.exemptAnnualLeave() && leavePayType != null && base > stopWorkPaid) {
            if ("PAID_ANNUAL".equals(leavePayType)) {
                return new ShiftEvaluation(base, 0L, base, 0L, 0, 0, "PAID_LEAVE", "Nghỉ phép đã duyệt");
            }
            if ("PAID_PERSONAL".equals(leavePayType)) {
                return new ShiftEvaluation(base, 0L, base, 0L, 0, 0, "PAID_PERSONAL_LEAVE", "Nghỉ phép đã duyệt");
            }
        }

        return new ShiftEvaluation(
                base,
                0L,
                stopWorkPaid,
                Math.max(0L, base - stopWorkPaid),
                0,
                0,
                "EXCUSED_STOP_WORK",
                context.ruleService().buildStopWorkNote(rule)
        );
    }
}
