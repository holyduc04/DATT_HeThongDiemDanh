package com.attendance.module.auth.model;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.UserRole;
import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "job_titles")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@EntitySchema(
        type = EntityType.JOB_TITLE,
        name = "Chức danh",
        aliases = {"chức danh", "vị trí", "chức vụ", "vị trí công việc", "job title"}
)
public class JobTitle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @SchemaField(label = "Mã chức danh", aliases = {"mã", "ký hiệu"}, isPublic = true)
    @Column(name = "title_code", unique = true, nullable = false, length = 50)
    private String titleCode;

    @SchemaField(label = "Tên chức danh", aliases = {"tên chức danh", "tên vị trí"}, isPublic = true)
    @Column(name = "title_name", nullable = false)
    private String titleName;

    @Builder.Default
    @Column(name = "level", nullable = false)
    private Integer level = 1;

    @Builder.Default
    @Column(name = "default_role", nullable = false, length = 50)
    private String defaultRole = UserRole.STAFF.value();

    @SchemaField(label = "Mô tả công việc", aliases = {"mô tả", "nhiệm vụ"}, isPublic = true)
    @Column(name = "description", length = 500)
    private String description;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "job_title_permissions",
            joinColumns = @JoinColumn(name = "job_title_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id")
    )
    @Builder.Default
    private Set<Permission> permissions = new HashSet<>();

    @Builder.Default
    @Column(name = "status", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private AccountStatus status = AccountStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    public boolean isDirector() {
        String code = titleCode != null ? titleCode.trim().toUpperCase() : "";
        String role = defaultRole != null ? defaultRole.trim().toUpperCase() : "";
        return "CEO".equals(code) || "DIRECTOR".equals(code)
                || "ROLE_DIRECTOR".equals(role) || "ROLE_EXECUTIVE".equals(role)
                || (level != null && level >= 2)
                || (titleName != null && titleName.toLowerCase().contains("giám đốc"));
    }

    public boolean isManager() {
        String code = titleCode != null ? titleCode.trim().toUpperCase() : "";
        String role = defaultRole != null ? defaultRole.trim().toUpperCase() : "";
        return "DEPT_HEAD".equals(code) || "ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role);
    }

    public boolean isSpecialist() {
        String code = titleCode != null ? titleCode.trim().toUpperCase() : "";
        String role = defaultRole != null ? defaultRole.trim().toUpperCase() : "";
        return "SPECIALIST".equals(code) || "ROLE_SPECIALIST".equals(role);
    }

    public boolean isStaff() {
        String code = titleCode != null ? titleCode.trim().toUpperCase() : "";
        String role = defaultRole != null ? defaultRole.trim().toUpperCase() : "";
        return "OFFICIAL_STAFF".equals(code) || "ROLE_STAFF".equals(role) || "ROLE_EMPLOYEE".equals(role);
    }

    public boolean requiresDepartment() {
        return !isDirector();
    }
}
