package com.attendance.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.sql.Timestamp;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    private String action; // Ví dụ: "APPROVE_TIME_CORRECTION"
    private String entityName; // Tên bảng bị tác động (Ví dụ: "Attendance")
    private Long entityId; // ID của bản ghi bị tác động

    private String performedBy; // Tên/Email của người thực hiện hành động (Manager)

    @Column(columnDefinition = "TEXT")
    private String oldValues; // Lưu chuỗi JSON hoặc text giá trị trước khi sửa

    @Column(columnDefinition = "TEXT")
    private String newValues; // Lưu chuỗi JSON hoặc text giá trị sau khi sửa

    @Builder.Default
    private Timestamp timestamp = new Timestamp(System.currentTimeMillis());
}
