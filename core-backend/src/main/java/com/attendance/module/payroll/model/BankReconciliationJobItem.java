package com.attendance.module.payroll.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "bank_reconciliation_job_items", uniqueConstraints = {
        @UniqueConstraint(name = "uk_bank_recon_job_item_idx", columnNames = {"job_id", "item_index"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankReconciliationJobItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "item_index", nullable = false)
    private Integer itemIndex;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "disbursement_item_id")
    private Long disbursementItemId;

    @Column(name = "event_id", length = 120)
    private String eventId;

    @Column(name = "signed_payload", nullable = false, columnDefinition = "TEXT")
    private String signedPayload;

    @Column(name = "signature", nullable = false, length = 2000)
    private String signature;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;
}
