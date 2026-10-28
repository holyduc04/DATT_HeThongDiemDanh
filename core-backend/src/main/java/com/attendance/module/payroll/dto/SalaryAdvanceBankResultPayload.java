package com.attendance.module.payroll.dto;

import com.attendance.module.payroll.model.SalaryAdvance;

import java.time.OffsetDateTime;

/** Exact JSON bytes of this value are verified against the bank signature. */
public record SalaryAdvanceBankResultPayload(
        String eventId,
        String bankProvider,
        Long advanceId,
        Long userId,
        Long amount,
        String currency,
        String reference,
        String recipientAccountHash,
        String recipientAccountName,
        String recipientBankName,
        String recipientBankBin,
        String status,
        String bankTransactionId,
        String evidenceReference,
        String failureReason,
        OffsetDateTime occurredAt) { }
