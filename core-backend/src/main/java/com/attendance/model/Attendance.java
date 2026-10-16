package com.attendance.model;

import com.attendance.enums.AttendanceStatus;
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
    @UniqueConstraint(name = "uk_attendance_user_date_shift", columnNames = {"user_id", "date", "shift_id"})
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

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @PrePersist
    protected void setTenantFromUser() {
        if (tenantId == null && user != null) {
            tenantId = user.getTenantId();
        }
    }

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id")
    private Shift shift;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    private Date date;
    private Timestamp checkInTime;

    @Convert(converter = AttendanceStatusConverter.class)
    @Column(name = "status", length = 50)
    private AttendanceStatus status;

    private String note;

    @Column(name = "total_hours")
    private Integer totalHours; // Lưu tổng số phút làm việc thực tế

    @Builder.Default
    @Column(name = "overtime_minutes")
    private Integer overtimeMinutes = 0;

    @Builder.Default
    @Column(name = "night_hours")
    private Integer nightHours = 0;

    @Builder.Default
    @Column(name = "break_duration_minutes")
    private Integer breakDurationMinutes = 0;

    @Builder.Default
    @Column(name = "is_overnight")
    private Boolean isOvernight = false;

    @Builder.Default
    @Column(name = "is_cross_branch")
    private Boolean isCrossBranch = false;

    @Builder.Default
    @Column(name = "verification_mode", length = 50)
    private String verificationMode = "GPS_OR_IP";

    // Tọa độ và IP thực tế lúc Check-in
    @Column(name = "actual_latitude")
    private Double actualLatitude;

    @Column(name = "actual_longitude")
    private Double actualLongitude;

    @Column(name = "actual_accuracy")
    private Double actualAccuracy;

    @Column(name = "actual_distance_meters")
    private Double actualDistanceMeters;

    @Column(name = "actual_ip", length = 45)
    private String actualIp;

    // Tọa độ và IP thực tế lúc Check-out
    @Column(name = "check_out_latitude")
    private Double checkOutLatitude;

    @Column(name = "check_out_longitude")
    private Double checkOutLongitude;

    @Column(name = "check_out_accuracy")
    private Double checkOutAccuracy;

    @Column(name = "check_out_distance_meters")
    private Double checkOutDistanceMeters;

    @Column(name = "check_out_ip", length = 45)
    private String checkOutIp;

    @Column(name = "snapshot_path")
    private String snapshotPath;

    @Column(name = "snapshot_out_path")
    private String snapshotOutPath; // Ảnh lúc ra về

    @Column(name = "check_out_time")
    private java.sql.Timestamp checkOutTime;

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
