package com.attendance.module.attendance.model;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.AttendanceVerifyMethod;
import com.attendance.module.auth.model.Branch;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.sql.Timestamp;

@Entity
@Table(name = "attendance_logs", indexes = {
        @Index(name = "idx_att_log_attendance_event", columnList = "attendance_id, event_type, event_time"),
        @Index(name = "idx_att_log_branch", columnList = "branch_id")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attendance_id", nullable = false)
    private Long attendanceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attendance_id", insertable = false, updatable = false)
    @JsonIgnore
    private Attendance attendance;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 20)
    private AttendanceLogEventType eventType;

    @Column(name = "event_time", nullable = false)
    private Timestamp eventTime;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "verify_method", nullable = false, length = 20)
    private AttendanceVerifyMethod verifyMethod = AttendanceVerifyMethod.FACE_GPS;

    @Column(name = "branch_id")
    private Long branchId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", insertable = false, updatable = false)
    @JsonIgnore
    private Branch branch;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "snapshot_path", length = 500)
    private String snapshotPath;
}
