package com.attendance.model;

import com.attendance.enums.ApprovalStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.sql.Timestamp;

@Entity
@Table(name = "attendance_corrections")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceCorrection {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @PrePersist
    protected void setTenantFromUser() {
        if (tenantId == null && user != null) {
            tenantId = user.getTenantId();
        }
    }

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user; // Người làm đơn

    @ManyToOne
    @JoinColumn(name = "attendance_id")
    private Attendance attendance; // Bản ghi điểm danh bị sai

    // Giờ mà nhân viên muốn sửa thành
    private Timestamp requestedCheckInTime;
    private Timestamp requestedCheckOutTime;

    @Column(columnDefinition = "TEXT")
    private String reason; // Lý do giải trình (Quên chấm công, hệ thống lỗi...)

    // Trạng thái: PENDING (Chờ duyệt), APPROVED (Đã duyệt), REJECTED (Từ chối)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private ApprovalStatus status = ApprovalStatus.PENDING;

    @ManyToOne
    @JoinColumn(name = "approver_id")
    private User approver; // Manager/Admin người duyệt đơn

    @Builder.Default
    private Timestamp createdAt = new Timestamp(System.currentTimeMillis());
}
