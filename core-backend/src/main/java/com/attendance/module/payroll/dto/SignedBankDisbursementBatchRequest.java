package com.attendance.module.payroll.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Batch of independently RSA-signed bank reconciliation events for a disbursement order. */
public record SignedBankDisbursementBatchRequest(
        @Size(max = 255) String fileName,
        @NotEmpty @Size(max = 5000) List<@Valid SignedBankDisbursementResultRequest> items) {
}
