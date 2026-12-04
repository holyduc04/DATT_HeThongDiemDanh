package com.attendance.module.leave.model;

import com.attendance.module.auth.model.User;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "approval_decisions", indexes = {
        @Index(name = "idx_approval_decision_req", columnList = "request_type, request_id"),
        @Index(name = "idx_approval_decision_approver", columnList = "approver_id")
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

    @Column(name = "request_type", length = 32, nullable = false)
    private String requestType; // LEAVE, ATTENDANCE_CORRECTION, SHIFT_SWAP

    @Column(name = "request_id", nullable = false)
    private Long requestId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "request_id", insertable = false, updatable = false)
    @JsonIgnore
    private EmployeeRequest request;

    @Column(name = "approver_id", nullable = false)
    private Long approverId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approver_id", insertable = false, updatable = false)
    @JsonIgnore
    private User approver;

    @Column(name = "decision", length = 24, nullable = false)
    private String decision; // APPROVED, REJECTED

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
