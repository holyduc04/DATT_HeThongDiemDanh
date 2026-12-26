package com.attendance.module.payroll.model;

import com.attendance.module.auth.model.User;

import com.attendance.enums.ApprovalStatus;
import com.attendance.module.chatbot.engine.kg.GraphFacetEntity;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Timestamp;

@Entity
@GraphFacetEntity(
        domain = "PAYROLL",
        facetKey = "salaryAdvances",
        requiredPermission = "payroll:read",
        orderByColumn = "id",
        latestOnly = false,
        excludedColumns = {"recipient_account_hash", "disbursement_evidence"}
)
@Table(name = "salary_advances")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAdvance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "month", nullable = false)
    private Integer month;

    @Column(name = "year", nullable = false)
    private Integer year;

    @Column(name = "amount", nullable = false)
    private Long amount;

    @Column(name = "submitted_policy_id")
    private Long submittedPolicyId;

    @Column(name = "approved_policy_id")
    private Long approvedPolicyId;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private ApprovalStatus status = ApprovalStatus.PENDING;

    @Column(name = "reason")
    private String reason;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private Timestamp approvedAt;

    @Column(name = "disbursement_status", nullable = false, length = 20)
    @Builder.Default
    private String disbursementStatus = "PENDING";

    @Column(name = "disbursement_reference", length = 120)
    private String disbursementReference;

    @Column(name = "disbursement_evidence", length = 500)
    private String disbursementEvidence;

    @Column(name = "recipient_account_hash", length = 64)
    private String recipientAccountHash;

    @Column(name = "recipient_account_name", length = 150)
    private String recipientAccountName;

    @Column(name = "recipient_bank_name", length = 120)
    private String recipientBankName;

    @Column(name = "recipient_bank_bin", length = 16)
    private String recipientBankBin;

    @Column(name = "bank_result_occurred_at")
    private Timestamp bankResultOccurredAt;

    @Column(name = "disbursement_requested_at")
    private Timestamp disbursementRequestedAt;

    @Column(name = "bank_provider", length = 30)
    private String bankProvider;

    @Column(name = "bank_event_id", length = 100)
    private String bankEventId;

    @Column(name = "bank_transaction_id", length = 120)
    private String bankTransactionId;

    @Column(name = "bank_evidence_reference", length = 500)
    private String bankEvidenceReference;

    @Column(name = "bank_verified_at")
    private Timestamp bankVerifiedAt;

    @Column(name = "disbursement_failure_reason", length = 500)
    private String disbursementFailureReason;

    @Column(name = "disbursed_by")
    private Long disbursedBy;

    @Column(name = "disbursed_at")
    private Timestamp disbursedAt;

    @Column(name = "created_at")
    private Timestamp createdAt;

    @Column(name = "updated_at")
    private Timestamp updatedAt;

    @PrePersist
    protected void onCreate() {
        long now = System.currentTimeMillis();
        this.createdAt = new Timestamp(now);
        this.updatedAt = new Timestamp(now);
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = new Timestamp(System.currentTimeMillis());
    }
}
