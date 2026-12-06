package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationDeliveryStatus;
import com.attendance.enums.FaceVerificationMessageDirection;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Nhat ky ben vung cho moi goi tin di qua verify.request.q / verify.result.q / verify.dlq.q.
 */
@Entity
@Table(
        name = "face_verification_messages",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_fvm_message_id", columnNames = {"message_id"})
        },
        indexes = {
                @Index(name = "idx_fvm_job_created", columnList = "job_id, created_at"),
                @Index(name = "idx_fvm_outbox", columnList = "direction, delivery_status, created_at")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FaceVerificationMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_id", nullable = false, length = 36)
    private String messageId;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 20)
    private FaceVerificationMessageDirection direction;

    @Column(name = "queue_name", nullable = false, length = 64)
    private String queueName;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_status", nullable = false, length = 20)
    private FaceVerificationDeliveryStatus deliveryStatus;

    @Builder.Default
    @Column(name = "attempt_no", nullable = false)
    private Integer attemptNo = 1;

    @Column(name = "payload_json", nullable = false, length = 16000)
    private String payloadJson;

    @Column(name = "error_detail", length = 500)
    private String errorDetail;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;
}
