package com.attendance.module.adjustment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** A document pointer for manual reconciliation; reporting it never settles debt. */
public record PayrollAdjustmentRecoveryEvidenceRequest(
        @NotNull Kind kind,
        @NotBlank @Size(max = 150) String referenceCode,
        @NotBlank @Pattern(regexp = "[0-9a-fA-F]{64}") String documentSha256,
        @NotNull BigDecimal recoveredAmount,
        @NotBlank @Size(max = 10) String currency,
        @NotNull OffsetDateTime occurredAt,
        @Size(max = 500) String note) {
    public enum Kind { BANK_CREDIT, SET_OFF }
}
