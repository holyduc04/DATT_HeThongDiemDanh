package com.attendance.module.adjustment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Exactly one of caseId and preIntakeId must be supplied. */
public record OpenPaidTimesheetAdjustmentRequest(
        Long caseId,
        Long preIntakeId,
        @NotBlank @Size(max = 500) String reason) {
}
