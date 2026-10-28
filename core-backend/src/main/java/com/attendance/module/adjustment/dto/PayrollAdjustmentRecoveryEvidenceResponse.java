package com.attendance.module.adjustment.dto;

import java.time.LocalDateTime;

public record PayrollAdjustmentRecoveryEvidenceResponse(
        Long id, String kind, String referenceCode, String documentSha256,
        String note, String status, Long reportedBy, LocalDateTime reportedAt) {
}
