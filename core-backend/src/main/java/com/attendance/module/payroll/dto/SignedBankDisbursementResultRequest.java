package com.attendance.module.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The signature covers the exact UTF-8 bytes in payload, without JSON reserialization. */
public record SignedBankDisbursementResultRequest(
        @NotBlank @Size(max = 10000) String payload,
        @NotBlank @Size(max = 2000) String signature) {
}
