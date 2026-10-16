package com.attendance.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "approval_decisions", indexes = {
        @Index(name = "idx_approval_decision_req", columnList = "tenant_id, request_type, request_id"),
        @Index(name = "idx_approval_decision_approver", columnList = "tenant_id, approver_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApprovalDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "request_type", length = 32, nullable = false)
    private String requestType; // LEAVE, ATTENDANCE_CORRECTION, SHIFT_SWAP

    @Column(name = "request_id", nullable = false)
    private Long requestId;

    @Column(name = "approver_id", nullable = false)
    private Long approverId;

    @Column(name = "decision", length = 24, nullable = false)
    private String decision; // APPROVED, REJECTED

    @Column(name = "delegated_from_user_id")
    private Long delegatedFromUserId;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
