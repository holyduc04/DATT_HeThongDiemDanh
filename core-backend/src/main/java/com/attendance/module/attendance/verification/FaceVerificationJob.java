package com.attendance.module.attendance.verification;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.FaceVerificationJobStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Date;
import java.time.LocalDateTime;

/**
 * Source of Truth cho 1 luot cham cong bat dong bo (1 CHECK_IN hoac 1 CHECK_OUT).
 * Noi chat voi attendances qua UNIQUE(attendance_id, event_type) va 1-1 voi attendance_logs.
 */
@Entity
@Table(
        name = "face_verification_jobs",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_fvj_job_uuid", columnNames = {"job_uuid"}),
                @UniqueConstraint(name = "uk_fvj_idempotency", columnNames = {"idempotency_key"}),
                @UniqueConstraint(name = "uk_fvj_att_event", columnNames = {"attendance_id", "event_type"}),
                @UniqueConstraint(name = "uk_fvj_att_log", columnNames = {"attendance_log_id"})
        },
        indexes = {
                @Index(name = "idx_fvj_status_created", columnList = "status, created_at"),
                @Index(name = "idx_fvj_user_shift", columnList = "user_id, work_date, shift_id, event_type, status"),
                @Index(name = "idx_fvj_stuck", columnList = "status, published_at")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FaceVerificationJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_uuid", nullable = false, length = 36)
    private String jobUuid;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "shift_id", nullable = false)
    private Long shiftId;

    @Column(name = "work_date", nullable = false)
    private Date workDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 16)
    private AttendanceLogEventType eventType;

    @Column(name = "captured_at", nullable = false)
    private LocalDateTime capturedAt;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    @Column(name = "frame_keys_json", nullable = false, length = 4000)
    private String frameKeysJson;

    @Column(name = "best_frame_key", length = 255)
    private String bestFrameKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private FaceVerificationJobStatus status;

    @Column(name = "verify_result_code", length = 32)
    private String verifyResultCode;

    @Column(name = "result_payload_json", length = 16000)
    private String resultPayloadJson;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Builder.Default
    @Column(name = "publish_attempts", nullable = false)
    private Integer publishAttempts = 0;

    @Builder.Default
    @Column(name = "retry_count", nullable = false)
    private Integer retryCount = 0;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "worker_id", length = 64)
    private String workerId;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "applied_at")
    private LocalDateTime appliedAt;

    @Builder.Default
    @Column(name = "frames_cleaned", nullable = false)
    private Boolean framesCleaned = false;

    @Column(name = "attendance_id")
    private Long attendanceId;

    @Column(name = "attendance_log_id")
    private Long attendanceLogId;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "review_action", length = 24)
    private String reviewAction;

    @Column(name = "review_reason", length = 500)
    private String reviewReason;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
