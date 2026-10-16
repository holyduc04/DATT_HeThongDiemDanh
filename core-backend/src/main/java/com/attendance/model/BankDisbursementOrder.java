package com.attendance.model;

import com.attendance.enums.DisbursementOrderStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "bank_disbursement_orders", uniqueConstraints = {
        @UniqueConstraint(name = "uk_disbursement_order_code", columnNames = {"order_code"}),
        @UniqueConstraint(name = "uk_disbursement_order_period", columnNames = {"tenant_id", "period_id"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankDisbursementOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "payroll_revision_id")
    private Long payrollRevisionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "period_id", insertable = false, updatable = false)
    private PayrollPeriod period;

    @Column(name = "order_code", nullable = false, length = 50)
    private String orderCode;

    @Builder.Default
    @Column(name = "bank_provider", nullable = false, length = 30)
    private String bankProvider = "VIETINBANK";

    @Column(name = "total_amount", nullable = false)
    private Long totalAmount;

    @Column(name = "total_recipients", nullable = false)
    private Integer totalRecipients;

    @Column(name = "payload_hash", length = 64)
    private String payloadHash; // SHA-256 canonical hash (64 hex characters)

    @Column(name = "signature", columnDefinition = "TEXT")
    private String signature; // Base64 RSA-SHA256 digital signature

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    @Column(name = "signed_by_user_id")
    private Long signedByUserId;

    @Column(name = "signed_by_name", length = 150)
    private String signedByName;

    @Column(name = "signed_at")
    private LocalDateTime signedAt;

    @Column(name = "bank_transaction_id", length = 100)
    private String bankTransactionId; // FT code từ Ngân hàng

    @Builder.Default
    @Column(name = "status", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private DisbursementOrderStatus status = DisbursementOrderStatus.DRAFT;

    @Column(name = "error_details", columnDefinition = "TEXT")
    private String errorDetails;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
