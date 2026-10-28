package com.attendance.module.adjustment.dto;

import java.time.LocalDateTime;

public record PayrollAdjustmentSalaryAdvanceCandidateResponse(
        Long id,
        Long userId,
        String userFullName,
        Integer month,
        Integer year,
        Long amount,
        String bankEventId,
        LocalDateTime bankVerifiedAt) { }
