package com.attendance.module.payroll.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** One bank event for one disbursement item. All fields are inside the signed payload. */
public record BankDisbursementResultPayload(
        String eventId,
        String bankProvider,
        String orderCode,
        String orderPayloadHash,
        Long itemId,
        BigDecimal amount,
        String currency,
        String recipientAccountHash,
        String status,
        String bankTransactionId,
        String evidenceReference,
        String failureReason,
        OffsetDateTime occurredAt) {
}
