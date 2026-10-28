package com.attendance.module.adjustment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Independent accountant reconciliation decision for one recovery document. */
public record PayrollAdjustmentRecoveryEvidenceDecisionRequest(
        @NotBlank @Size(max = 500) String note) {
}
