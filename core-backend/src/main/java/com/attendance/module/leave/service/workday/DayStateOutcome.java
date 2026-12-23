package com.attendance.module.leave.service.workday;

/**
 * Kết quả phân loại trả ra bởi 1 mắt xích trong {@link DayStateRule} Chain of Responsibility.
 */
public record DayStateOutcome(
        DayState dayState,
        String displayLabel
) {
}
