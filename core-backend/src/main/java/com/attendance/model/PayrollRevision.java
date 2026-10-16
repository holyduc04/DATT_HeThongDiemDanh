package com.attendance.model;

import com.attendance.enums.PayrollRevisionState;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_revisions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_payroll_rev_run_rev", columnNames = {"tenant_id", "run_id", "revision_number"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "revision_number", nullable = false)
    private Integer revisionNumber;

    @Column(name = "state", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private PayrollRevisionState state = PayrollRevisionState.DRAFT;

    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Column(name = "maker_id")
    private Long makerId;

    @Column(name = "checker_id")
    private Long checkerId;

    @Column(name = "approver_id")
    private Long approverId;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
