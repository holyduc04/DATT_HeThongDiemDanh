package com.attendance.module.adjustment.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PayrollAdjustmentRunResponse(
        Long id, Long caseId, Integer attemptNo, Long originalRevisionId, Long baselineRevisionId,
        Long comparisonRevisionId, Long userId, String userFullName, Integer sourceTimesheetRevision,
        Long sourceDecisionId, Long sourceBankEvidenceId,
        BigDecimal originalNetSalary, BigDecimal baselineNetSalary,
        BigDecimal comparisonNetSalary, BigDecimal deltaAmount, String currency,
        String contentHash, String state, Long makerId, Long hrConfirmerId,
        Long approverId, Long rejectedBy, String rejectionReason,
        LocalDateTime createdAt, LocalDateTime hrConfirmedAt, LocalDateTime approvedAt) { }
