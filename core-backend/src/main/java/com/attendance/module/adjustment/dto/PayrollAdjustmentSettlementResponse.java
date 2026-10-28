package com.attendance.module.adjustment.dto;

import java.math.BigDecimal;

/** Accountant view of one approved adjustment and its current payment attempt. */
public record PayrollAdjustmentSettlementResponse(
        Long runId, Long obligationId, String direction, BigDecimal amount, String currency,
        String obligationState, Long orderId, Integer attemptNumber, String orderCode,
        String orderStatus, String orderPayloadHash, String orderSignature,
        String recipientName, String recipientAccountName, String recipientBankName,
        String recipientMaskedAccountNumber, String bankTransactionId,
        String evidenceReference, String failureReason,
        String recoveryEvidenceReference, String recoveryEvidenceStatus) {
}
