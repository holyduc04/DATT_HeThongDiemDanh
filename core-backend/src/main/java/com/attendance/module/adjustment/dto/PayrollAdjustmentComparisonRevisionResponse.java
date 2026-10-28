package com.attendance.module.adjustment.dto;

import java.time.LocalDateTime;

public record PayrollAdjustmentComparisonRevisionResponse(
        Long id, Integer revisionNumber, Integer timesheetRevisionNumber,
        String state, LocalDateTime createdAt) {
}
