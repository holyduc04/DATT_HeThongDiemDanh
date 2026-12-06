package com.attendance.module.auth.model;

import com.attendance.enums.AccountStatus;
import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

@Entity
@Table(name = "departments")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@EntitySchema(
        type = EntityType.DEPARTMENT,
        name = "Phòng ban",
        aliases = {"phòng", "phong", "ban", "bộ phận", "bo phan", "bộ phần"}
)
public class Department {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @SchemaField(label = "Mã phòng ban", aliases = {"mã", "ký hiệu", "code"}, isPublic = true)
    @Column(name = "department_code", unique = true, nullable = false, length = 50)
    private String departmentCode;

    @SchemaField(label = "Tên phòng ban", aliases = {"tên", "tên phòng"}, isPublic = true)
    @Column(name = "department_name", nullable = false)
    private String departmentName;

    @Column(name = "domain", length = 50)
    private String domain;

    @SchemaField(label = "Chức năng nhiệm vụ", aliases = {"chức năng", "nhiệm vụ", "mô tả", "làm gì", "phụ trách việc gì"}, isPublic = true)
    @Column(name = "description", length = 500)
    private String description;

    @SchemaField(label = "Thuộc chi nhánh", aliases = {"chi nhánh", "ở chi nhánh nào", "trực thuộc chi nhánh"}, isPublic = true)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @SchemaField(label = "Trưởng phòng", aliases = {"trưởng phòng", "truong phong", "quản lý", "sếp", "người phụ trách"}, isPublic = true)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private User manager;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Department parent;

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
}
