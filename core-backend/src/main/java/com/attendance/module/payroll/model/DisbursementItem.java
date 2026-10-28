package com.attendance.module.payroll.model;

import com.attendance.module.auth.model.User;

import com.attendance.enums.DisbursementItemStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "disbursement_items", uniqueConstraints = {
        @UniqueConstraint(name = "uk_disb_item_obligation", columnNames = {"obligation_id"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DisbursementItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "obligation_id", nullable = false)
    private Long obligationId;

    @Column(name = "recipient_user_id")
    private Long recipientUserId;

    @Column(name = "recipient_name", length = 255)
    private String recipientName;

    @Column(name = "recipient_account_name", length = 150)
    private String recipientAccountName;

    @Column(name = "recipient_bank_name", length = 120)
    private String recipientBankName;

    @Column(name = "recipient_account_last4", length = 4)
    private String recipientAccountLast4;

    @JsonIgnore
    @Column(name = "recipient_account_hash", length = 64)
    private String recipientAccountHash;

    @Column(name = "amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(name = "currency", length = 10, nullable = false)
    @Builder.Default
    private String currency = "VND";

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private DisbursementItemStatus status = DisbursementItemStatus.RESERVED;

    @Builder.Default
    @Column(name = "active_attempt", nullable = false)
    private Boolean activeAttempt = true;

    @Column(name = "bank_transaction_id", length = 100)
    private String bankTransactionId;

    @Column(name = "evidence_reference", length = 500)
    private String evidenceReference;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "reconciled_by_user_id")
    private Long reconciledByUserId;

    @Column(name = "reconciled_at")
    private LocalDateTime reconciledAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Transient
    public String getRecipientMaskedAccountNumber() {
        return recipientAccountLast4 == null ? null : "••••" + recipientAccountLast4;
    }
}
