package com.attendance.module.leave.model;

import com.attendance.module.auth.model.User;

import com.attendance.enums.ApprovalStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "leave_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LeaveRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "request_kind", nullable = false, length = 16)
    private String requestKind;

    @Column(name = "pay_policy", length = 40)
    private String payPolicy;

    @Builder.Default
    @OneToMany(mappedBy = "leaveRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("leaveDate ASC")
    private List<LeaveRequestDay> days = new ArrayList<>();

    @Builder.Default
    @Column(name = "accept_unpaid_excess", nullable = false)
    private Boolean acceptUnpaidExcess = false;

    @Builder.Default
    @Column(name = "accept_unpaid_leave", nullable = false)
    private Boolean acceptUnpaidLeave = false;

    @Column(name = "personal_leave_event")
    private String personalLeaveEvent;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Builder.Default
    @Column(name = "approval_effects_recorded", nullable = false)
    private Boolean approvalEffectsRecorded = false;

    @Builder.Default
    @Column(name = "insurance_claim_status", nullable = false)
    private String insuranceClaimStatus = "NOT_APPLICABLE";

    @Column(name = "insurance_claim_reference")
    private String insuranceClaimReference;

    @Column(name = "insurance_claim_note")
    private String insuranceClaimNote;

    @Column(name = "insurance_benefit_amount")
    private Long insuranceBenefitAmount;

    @Column(name = "ot_shift_id")
    private Long otShiftId;

    @Column(name = "ot_start_at")
    private LocalDateTime otStartAt;

    @Column(name = "ot_end_at")
    private LocalDateTime otEndAt;

    @Column(name = "start_date", nullable = false)
    private Date startDate;

    @Column(name = "end_date", nullable = false)
    private Date endDate;

    @Column(name = "reason", length = 500)
    private String reason;

    @Builder.Default
    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    private ApprovalStatus status = ApprovalStatus.PENDING;

    @Column(name = "attachment_path")
    private String attachmentPath;

    @Column(name = "created_at")
    private Timestamp createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = new Timestamp(System.currentTimeMillis());
    }
}
