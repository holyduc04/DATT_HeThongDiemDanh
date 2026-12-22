package com.attendance.module.leave.service.strategy;

import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.schedule.model.Shift;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Ngữ cảnh bất biến truyền vào {@link ShiftDayStrategy} để đánh giá công của 1 ca trong 1 ngày.
 */
public record ShiftDayEvaluationContext(
        LocalDate date,
        Shift shift,
        EffectiveDayRule rule,
        LocalDateTime checkIn,
        LocalDateTime checkOut,
        boolean absent,
        String leavePayType,
        Boolean leaveIsPaid,
        BigDecimal leaveSalaryRate,
        EffectiveDayRuleService ruleService
) {
}
