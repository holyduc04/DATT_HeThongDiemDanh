package com.attendance.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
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
    private User user; // Người làm đơn xin đổi ca

    @Column(name = "target_date", nullable = false)
    private Date targetDate; // Ngày muốn xin đổi ca

    @ManyToOne
    @JoinColumn(name = "current_shift_id")
    private Shift currentShift; // Ca hiện tại / ca mặc định

    @ManyToOne
    @JoinColumn(name = "requested_shift_id", nullable = false)
    private Shift requestedShift; // Ca mong muốn chuyển sang

    @Column(name = "reason", length = 500)
    private String reason; // Lý do xin đổi ca

    @Builder.Default
    @Column(name = "status", nullable = false)
    private String status = ApprovalStatus.PENDING.value();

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
