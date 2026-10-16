package com.attendance.model;

import com.attendance.enums.ApprovalStatus;
import jakarta.persistence.*;
import lombok.*;

import java.sql.Date;
import java.sql.Timestamp;

@Entity
@Table(name = "shift_change_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShiftChangeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user; // Người làm đơn xin đổi ca (Peer A)

    @ManyToOne
    @JoinColumn(name = "target_user_id")
    private User targetUser; // Người đổi ca cùng (Peer B)

    @Column(name = "target_date", nullable = false)
    private Date targetDate; // Ngày muốn xin đổi ca

    @ManyToOne
    @JoinColumn(name = "current_shift_id")
    private Shift currentShift; // Ca hiện tại / ca mặc định của Peer A

    @ManyToOne
    @JoinColumn(name = "requested_shift_id", nullable = false)
    private Shift requestedShift; // Ca mong muốn chuyển sang

    @Column(name = "target_schedule_id")
    private Long targetScheduleId;

    @Column(name = "reason", length = 500)
    private String reason; // Lý do xin đổi ca

    @Builder.Default
    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    private ApprovalStatus status = ApprovalStatus.PENDING;

    @Builder.Default
    @Column(name = "peer_accepted", nullable = false)
    private Boolean peerAccepted = false;

    @Column(name = "peer_accepted_at")
    private Timestamp peerAcceptedAt;

    @ManyToOne
    @JoinColumn(name = "approver_id")
    private User approver; // Manager/Admin người duyệt đơn

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "created_at")
    private Timestamp createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = new Timestamp(System.currentTimeMillis());
    }
}
