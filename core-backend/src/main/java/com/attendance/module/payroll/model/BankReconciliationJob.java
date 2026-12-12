package com.attendance.module.payroll.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "bank_reconciliation_jobs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankReconciliationJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Builder.Default
    @Column(name = "total_items", nullable = false)
    private Integer totalItems = 0;

    @Builder.Default
    @Column(name = "processed_items", nullable = false)
    private Integer processedItems = 0;

    @Builder.Default
    @Column(name = "succeeded_items", nullable = false)
    private Integer succeededItems = 0;

    @Builder.Default
    @Column(name = "skipped_duplicate_items", nullable = false)
    private Integer skippedDuplicateItems = 0;

    @Builder.Default
    @Column(name = "failed_items", nullable = false)
    private Integer failedItems = 0;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "submitted_by_user_id")
    private Long submittedByUserId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "expected_settlement_at")
    private LocalDateTime expectedSettlementAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
