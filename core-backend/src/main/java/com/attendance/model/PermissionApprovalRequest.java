package com.attendance.model;

import com.attendance.enums.PermissionApprovalRequestStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "permission_approval_requests", indexes = {
        @Index(name = "idx_perm_req_tenant_status", columnList = "tenant_id, status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PermissionApprovalRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "requester_id", nullable = false)
    private Long requesterId;

    @Column(name = "beneficiary_id", nullable = false)
    private Long beneficiaryId;

    @Column(name = "proposed_role", length = 64, nullable = false)
    private String proposedRole;

    @Column(name = "target_scope_type", length = 32, nullable = false)
    private String targetScopeType;

    @Column(name = "target_scope_id")
    private Long targetScopeId;

    @Column(name = "requested_actions", columnDefinition = "TEXT", nullable = false)
    private String requestedActions;

    @Column(name = "reason", length = 500, nullable = false)
    private String reason;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private PermissionApprovalRequestStatus status = PermissionApprovalRequestStatus.SUBMITTED;

    @Column(name = "approver_id")
    private Long approverId;

    @Column(name = "decision_at")
    private LocalDateTime decisionAt;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
