package com.attendance.module.system.model;

import com.attendance.module.auth.model.User;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Timestamp;
import java.util.Map;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLog {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "action", nullable = false, length = 100)
    private String action; // Ví dụ: "APPROVE_TIME_CORRECTION"

    @Column(name = "entity_name", nullable = false, length = 100)
    private String entityName; // Tên bảng/thực thể bị tác động (Ví dụ: "Attendance")

    @Column(name = "entity_id")
    private Long entityId; // ID của bản ghi bị tác động

    @Column(name = "performed_by_user_id")
    private Long performedByUserId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "performed_by_user_id", insertable = false, updatable = false)
    @JsonIgnore
    private User performedByUser;

    @Column(name = "performed_by_label", nullable = false, length = 255)
    private String performedByLabel; // Email/nhãn người thực hiện hoặc SYSTEM

    @Column(name = "old_values", columnDefinition = "JSON")
    private String oldValues; // JSON giá trị trước khi sửa

    @Column(name = "new_values", columnDefinition = "JSON")
    private String newValues; // JSON giá trị sau khi sửa

    @Builder.Default
    @Column(name = "created_at", nullable = false)
    private Timestamp createdAt = new Timestamp(System.currentTimeMillis());

    @Transient
    @JsonProperty("performedBy")
    public String getPerformedBy() {
        return this.performedByLabel;
    }

    /**
     * Chuẩn hóa chuỗi giá trị audit thành JSON hợp lệ trước khi ghi xuống cột JSON.
     */
    public static String normalizeJsonValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            OBJECT_MAPPER.readTree(trimmed);
            return trimmed;
        } catch (JsonProcessingException ignored) {
            try {
                return OBJECT_MAPPER.writeValueAsString(Map.of("detail", raw));
            } catch (JsonProcessingException ex) {
                return "{\"detail\":\"\"}";
            }
        }
    }

    @PrePersist
    @PreUpdate
    private void normalizeBeforeSave() {
        if (this.performedByLabel == null || this.performedByLabel.isBlank()) {
            this.performedByLabel = "SYSTEM";
        }
        if (this.createdAt == null) {
            this.createdAt = new Timestamp(System.currentTimeMillis());
        }
        this.oldValues = normalizeJsonValue(this.oldValues);
        this.newValues = normalizeJsonValue(this.newValues);
    }
}
