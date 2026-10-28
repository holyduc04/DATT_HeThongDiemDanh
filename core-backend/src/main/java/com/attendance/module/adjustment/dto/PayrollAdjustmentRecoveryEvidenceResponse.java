package com.attendance.module.adjustment.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PayrollAdjustmentRecoveryEvidenceResponse(
        Long id, String kind, String referenceCode, String documentSha256,
        BigDecimal recoveredAmount, String currency, LocalDateTime occurredAt,
        String note, String status, Long reportedBy, LocalDateTime reportedAt,
        Long verifiedBy, LocalDateTime verifiedAt, String verificationNote) {
}
