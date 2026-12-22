package com.attendance.module.leave.service.strategy;

import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.leave.service.EffectiveDayRuleService.ShiftEvaluation;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Chiến lược cho ngày làm việc (ngày thường, ngày làm bù, hoặc ngày điều chỉnh khung giờ hiệu lực).
 */
@Component
@Order(30)
public class WorkingDayShiftStrategy implements ShiftDayStrategy {

    @Override
    public boolean supports(EffectiveDayRule rule) {
        return rule != null && rule.isWorkingDay() && rule.countsInNominalWorkdays();
    }

    @Override
    public ShiftEvaluation evaluate(ShiftDayEvaluationContext context) {
        EffectiveDayRule rule = context.rule();
        long base = rule.baseMinutes();

        if (context.leavePayType() != null) {
            return evaluateLeave(base, context.leavePayType(), context.leaveIsPaid(), context.leaveSalaryRate());
        }
        if (context.absent()) {
            return new ShiftEvaluation(base, 0L, 0L, base, 0, 0, "ABSENT", "Vắng mặt");
        }

        EffectiveDayRuleService ruleService = context.ruleService();
        int regularWorked = ruleService.calculateRegularWorkedMinutes(
                context.date(), context.checkIn(), context.checkOut(), context.shift(), rule);
        long paid = ruleService.calculatePaidMinutes(rule, regularWorked);
        int late = ruleService.calculateLateMinutes(context.date(), context.checkIn(), rule, 0);
        int early = ruleService.calculateEarlyMinutes(context.date(), context.checkOut(), rule);

        return new ShiftEvaluation(
                base,
                regularWorked,
                paid,
                Math.max(0L, base - paid),
                late,
                early,
                "WORKED",
                buildRecordedNote(late, early, rule, ruleService)
        );
    }

    private ShiftEvaluation evaluateLeave(long baseMinutes, String leavePayType, Boolean leaveIsPaid, BigDecimal leaveSalaryRate) {
        return switch (leavePayType) {
            case "PAID_ANNUAL" ->
                    new ShiftEvaluation(baseMinutes, 0L, baseMinutes, 0L, 0, 0, "PAID_LEAVE", "Nghỉ phép đã duyệt");
            case "PAID_PERSONAL" ->
                    new ShiftEvaluation(baseMinutes, 0L, baseMinutes, 0L, 0, 0, "PAID_PERSONAL_LEAVE", "Nghỉ phép đã duyệt");
            case "SOCIAL_INSURANCE" -> {
                long paid = (Boolean.TRUE.equals(leaveIsPaid) && leaveSalaryRate != null
                        && leaveSalaryRate.compareTo(BigDecimal.ZERO) > 0
                        && leaveSalaryRate.compareTo(new BigDecimal("100")) < 0)
                        ? Math.round(baseMinutes * leaveSalaryRate.doubleValue() / 100.0)
                        : 0L;
                yield new ShiftEvaluation(baseMinutes, 0L, paid, Math.max(0L, baseMinutes - paid),
                        0, 0, "SOCIAL_INSURANCE_LEAVE", "Nghỉ chế độ BHXH");
            }
            default ->
                    new ShiftEvaluation(baseMinutes, 0L, 0L, baseMinutes, 0, 0, "UNPAID_LEAVE", "Nghỉ không lương");
        };
    }

    private String buildRecordedNote(int lateMins, int earlyMins, EffectiveDayRule rule, EffectiveDayRuleService ruleService) {
        List<String> parts = new ArrayList<>();
        if (lateMins > 0 && earlyMins > 0) parts.add("Đi muộn & về sớm");
        else if (lateMins > 0) parts.add("Đi muộn");
        else if (earlyMins > 0) parts.add("Về sớm");
        if (rule.exceptionId() != null && rule.excusedMinutes() > 0) {
            parts.add(ruleService.buildAdjustedWindowNote(rule));
        }
        return String.join("; ", parts);
    }
}
