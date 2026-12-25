package com.attendance.module.workday.domain.model;

import java.time.LocalDate;

/**
 * Khoảng ngày hiệu lực của một kỳ chấm công (nối tiếp liên tục từ ngày chốt kỳ trước + 1 đến ngày chốt kỳ này).
 */
public record PeriodWindow(
        LocalDate startDate,
        LocalDate endDate,
        boolean provisional
) {
    public boolean hasDays() {
        return startDate != null && endDate != null && !endDate.isBefore(startDate);
    }
}
