package com.attendance.module.workday.domain.model;

import java.time.LocalDate;

/**
 * Chi tiết một ca làm việc chưa hoàn tất đang chặn xác nhận phòng ban hoặc khóa bảng công.
 */
public record ClosingBlocker(
        Long userId,
        String employeeName,
        LocalDate workDate,
        Long shiftId,
        String reason,
        WorkdayResolutionAction resolutionAction
) {
}
