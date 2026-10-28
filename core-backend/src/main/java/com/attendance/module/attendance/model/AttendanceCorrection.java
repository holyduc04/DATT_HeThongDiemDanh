package com.attendance.module.attendance.model;

import com.attendance.module.auth.model.User;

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


    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user; // Người làm đơn

    @ManyToOne
    @JoinColumn(name = "attendance_id")
    private Attendance attendance; // Bản ghi điểm danh bị sai

    @Column(name = "target_date", nullable = false)
    private java.sql.Date targetDate;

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

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Builder.Default
    private Timestamp createdAt = new Timestamp(System.currentTimeMillis());
}
