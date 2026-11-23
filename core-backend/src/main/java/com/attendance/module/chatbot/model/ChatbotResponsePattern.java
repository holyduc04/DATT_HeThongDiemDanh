package com.attendance.module.chatbot.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

/**
 * Lưu khuôn mẫu diễn đạt câu trả lời đã học từ Model (Response Style Distillation).
 * Tuyệt đối không chứa dữ liệu cá nhân/PII; mọi giá trị động đều được thay bằng placeholder ({{db_facts}}, {{policy_section}}...).
 */
@Entity
@Table(name = "chatbot_response_patterns")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatbotResponsePattern {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "situation_signature", nullable = false, length = 200)
    private String situationSignature;

    @Column(name = "template_text", nullable = false, columnDefinition = "TEXT")
    private String templateText;

    @Column(name = "required_placeholders", columnDefinition = "TEXT")
    private String requiredPlaceholders;

    @Builder.Default
    @Column(name = "usage_count", nullable = false)
    private Integer usageCount = 1;

    @Builder.Default
    @Column(name = "positive_feedback", nullable = false)
    private Integer positiveFeedback = 1;

    @Builder.Default
    @Column(name = "negative_feedback", nullable = false)
    private Integer negativeFeedback = 0;

    @Builder.Default
    @Column(name = "quality_score", nullable = false)
    private Double qualityScore = 1.0;

    @Builder.Default
    @Column(name = "is_verified", nullable = false)
    private Boolean isVerified = false;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
