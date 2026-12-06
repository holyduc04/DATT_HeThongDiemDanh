package com.attendance.module.attendance.model;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.Shift;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Date;
import java.sql.Timestamp;

@Entity
@Table(name = "attendances", uniqueConstraints = {
    @UniqueConstraint(name = "uk_attendance_user_date_shift", columnNames = {"user_id", "work_date", "shift_id"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Attendance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id")
    private Shift shift;

    @Column(name = "work_date", nullable = false)
    private Date date;

    @Column(name = "check_in_time")
    private Timestamp checkInTime;

    @Column(name = "check_out_time")
    private Timestamp checkOutTime;

    @Convert(converter = AttendanceStatusConverter.class)
    @Column(name = "status", length = 50)
    private AttendanceStatus status;

    @Column(name = "worked_minutes")
    private Integer workedMinutes; // Tổng số phút làm việc thực tế

    @Builder.Default
    @Column(name = "overtime_minutes", nullable = false)
    private Integer overtimeMinutes = 0;

    @Builder.Default
    @Column(name = "night_minutes", nullable = false)
    private Integer nightMinutes = 0;

    private String note;

    // Biến ảo dùng để nhận chuỗi ảnh từ Webcam do Frontend gửi xuống
    @Transient
    private String snapshotBase64;

    /**
     * Overload setter cho phép nhận String từ legacy code hoặc API payload
     */
    public void setStatus(String statusStr) {
        this.status = AttendanceStatus.fromString(statusStr);
    }

    public void setStatus(AttendanceStatus status) {
        this.status = status;
    }
}
