package com.attendance.module.system.model;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;
import java.time.LocalDate;

@Entity
@Table(name = "policies")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntitySchema(
        type = EntityType.POLICY,
        name = "Quy định / Quy chế công ty",
        aliases = {"quy chế", "quy định", "chính sách", "nội quy", "văn bản quy định"}
)
public class Policy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @SchemaField(label = "Tiêu đề quy chế", aliases = {"tiêu đề", "tên quy định", "tên quy chế"}, isPublic = true)
    @Column(nullable = false, length = 200)
    private String title;

    @SchemaField(label = "Lĩnh vực / Danh mục", aliases = {"danh mục", "lĩnh vực", "loại quy chế"}, isPublic = true)
    @Column(nullable = false, length = 80)
    private String category;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 20)
    private PolicyDocumentType documentType = PolicyDocumentType.POLICY;

    @SchemaField(label = "Tóm tắt nội dung", aliases = {"tóm tắt", "tóm lược", "nội dung chính"}, isPublic = true)
    @Column(length = 500)
    private String summary;

    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(name = "attachment_url", length = 500)
    private String attachmentUrl;

    @Column(name = "attachment_name", length = 255)
    private String attachmentName;

    @Column(name = "file_type", length = 50)
    private String fileType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PolicyVisibility visibility;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "required_permission_id")
    private Permission requiredPermission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @SchemaField(label = "Ngày có hiệu lực", aliases = {"hiệu lực", "ngày hiệu lực", "áp dụng từ ngày"}, isPublic = true)
    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    @Builder.Default
    @Column(nullable = false)
    private Boolean isActive = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by", nullable = false)
    private User updatedBy;

    @CreationTimestamp
    @Column(updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    private Timestamp updatedAt;
}
