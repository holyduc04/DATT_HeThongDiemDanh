package com.attendance.module.auth.model;

import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.enums.AccountStatus;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Timestamp;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "users")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntitySchema(
        type = EntityType.USER,
        name = "Nhân sự",
        aliases = {"nhân sự", "nhan su", "nhân viên", "nhan vien", "đồng nghiệp", "dong nghiep"}
)
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @SchemaField(label = "Họ và tên", aliases = {"tên", "họ tên", "họ và tên"}, isPublic = true)
    private String fullName;

    @SchemaField(label = "Email công vụ", aliases = {"email", "hòm thư"}, isPublic = true)
    @Column(name = "email", unique = true, length = 255)
    private String email;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String password;
    
    @Enumerated(EnumType.STRING)
    private AccountStatus status;

    @Builder.Default
    @Column(name = "must_change_password")
    private Boolean mustChangePassword = false;

    @Column(name = "password_updated_at")
    private Timestamp passwordUpdatedAt;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "reset_token", length = 128)
    private String resetToken;

    @Column(name = "reset_token_expiry")
    private Timestamp resetTokenExpiry;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(columnDefinition = "TEXT")
    private String faceEncoding;

    @Column(name = "department")
    private String department;

    @SchemaField(label = "Phòng ban", aliases = {"phòng ban", "bộ phận", "thuộc phòng"}, isPublic = true)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department departmentEntity;

    public String getDepartment() {
        if (departmentEntity != null && departmentEntity.getDepartmentName() != null) {
            return departmentEntity.getDepartmentName();
        }
        return department;
    }

    public Long getDepartmentId() {
        return departmentEntity != null ? departmentEntity.getId() : null;
    }

    public void setDepartmentEntity(Department departmentEntity) {
        this.departmentEntity = departmentEntity;
        if (departmentEntity != null) {
            this.department = departmentEntity.getDepartmentName();
        }
    }

    @Column(name = "role")
    private String role;

    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Builder.Default
    private Set<SystemRole> systemRoles = new HashSet<>();

    @SchemaField(label = "Chức danh", aliases = {"chức vụ", "vị trí", "chức danh"}, isPublic = true)
    @Column(name = "job_title")
    private String jobTitle;

    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_title_id")
    private JobTitle jobTitleEntity;

    public String getJobTitle() {
        if (jobTitleEntity != null && jobTitleEntity.getTitleName() != null) {
            return jobTitleEntity.getTitleName();
        }
        return jobTitle;
    }

    public Long getJobTitleId() {
        return jobTitleEntity != null ? jobTitleEntity.getId() : null;
    }

    public void setJobTitleEntity(JobTitle jobTitleEntity) {
        this.jobTitleEntity = jobTitleEntity;
        if (jobTitleEntity != null) {
            this.jobTitle = jobTitleEntity.getTitleName();
        }
    }

    @Column(name = "employee_code", unique = true, length = 20)
    private String employeeCode;

    // Map với cột avatar_path trong Database
    @Column(name = "avatar_path")
    private String avatarPath;

    // Biến ảo dùng để nhận chuỗi ảnh mã hóa từ Web (Không tạo cột trong MySQL)
    @Transient
    private String avatarBase64;

    @SchemaField(label = "Chi nhánh", aliases = {"chi nhánh", "cơ sở làm việc", "thuộc chi nhánh"}, isPublic = true)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @Column(name = "bank_account_number", length = 30)
    private String bankAccountNumber;

    @Column(name = "bank_account_name", length = 150)
    private String bankAccountName;

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "bank_bin", length = 10)
    private String bankBin;

    @Column(name = "personal_email", length = 150)
    private String personalEmail;

    @SchemaField(label = "Số điện thoại cá nhân", aliases = {"sđt", "điện thoại", "số điện thoại"}, isPublic = false)
    @Column(name = "phone_number", unique = true, length = 15)
    private String phoneNumber;

    @Column(name = "citizen_id", length = 20, unique = true)
    private String citizenId;

    @Column(name = "date_of_birth")
    private java.time.LocalDate dateOfBirth;

    @Column(name = "gender", length = 10)
    private String gender;

    @Transient
    private java.time.LocalDate startDate;

    @Transient
    private com.attendance.enums.EmploymentStatus employmentStatus;

    @Transient
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private java.math.BigDecimal initialBaseSalary;

    @Transient
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String salaryDecisionReference;

    @Transient
    private String annualLeaveCategory;

    @Transient
    private Integer initialAnnualLeaveDays;
}
