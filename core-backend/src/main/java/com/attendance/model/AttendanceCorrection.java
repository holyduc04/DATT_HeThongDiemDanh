package com.attendance.model;

import jakarta.persistence.*;
import lombok.Data;
import java.sql.Timestamp;

@Data
@Entity
@Table(name = "attendance_corrections")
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

    // Giờ mà nhân viên muốn sửa thành
    private Timestamp requestedCheckInTime;
    private Timestamp requestedCheckOutTime;

    @Column(columnDefinition = "TEXT")
    private String reason; // Lý do giải trình (Quên chấm công, hệ thống lỗi...)

    // Trạng thái: PENDING (Chờ duyệt), APPROVED (Đã duyệt), REJECTED (Từ chối)
    private String status = "PENDING";

    @ManyToOne
    @JoinColumn(name = "approver_id")
    private User approver; // Manager/Admin người duyệt đơn

    private Timestamp createdAt = new Timestamp(System.currentTimeMillis());
}