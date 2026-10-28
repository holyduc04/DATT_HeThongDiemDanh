package com.attendance.module.adjustment.dto;

import java.time.LocalDate;

public record PayrollAdjustmentLeaveCandidateResponse(
        Long id, Long userId, String userFullName, String requestKind,
        LocalDate startDate, LocalDate endDate, String reason, String status) {
}
