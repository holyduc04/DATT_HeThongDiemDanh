package com.attendance.module.adjustment.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PayrollAdjustmentCaseResponse(
        Long id,
        Long payrollRevisionId,
        Long payrollLineId,
        Long userId,
        String userFullName,
        PayrollAdjustmentCaseRequest.SourceKind sourceKind,
        Long sourceId,
        PayrollAdjustmentCaseRequest.CaseKind caseKind,
        String sourceStatusAtIntake,
        String originalRevisionHash,
        BigDecimal originalNetSalary,
        String reason,
        String status,
        Long createdBy,
        LocalDateTime createdAt) { }
