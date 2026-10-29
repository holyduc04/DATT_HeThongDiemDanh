package com.attendance.module.auth.model;

import com.attendance.module.schedule.model.Shift;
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
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String fullName;
    private String email;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String password;
@Enumerated(EnumType.STRING)
private AccountStatus status;

    @Builder.Default
    @Column(name = "must_change_password")
    private Boolean mustChangePassword = false;

    @Builder.Default
    @Column(name = "leave_balance")
    private Integer leaveBalance = 12;

    @Column(name = "password_updated_at")
    private Timestamp passwordUpdatedAt;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "reset_token", length = 128)
    private String resetToken;

    @Column(name = "reset_token_expiry")
    private Timestamp resetTokenExpiry;

    @Column(columnDefinition = "TEXT")
    private String faceEncoding;

    @Column(name = "department")
    private String department;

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

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Builder.Default
    private Set<SystemRole> systemRoles = new HashSet<>();

    @Column(name = "job_title")
    private String jobTitle;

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @ManyToOne
    @JoinColumn(name = "shift_id")
    private Shift shift;

    @Column(name = "base_salary")
    private Long baseSalary; // Legacy: salary is now resolved from approved contract versions.

    @Column(name = "bank_account_number", length = 30)
    private String bankAccountNumber;

    @Column(name = "bank_account_name", length = 150)
    private String bankAccountName;

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "bank_bin", length = 10)
    private String bankBin;

    @Builder.Default
    @Column(name = "insurance_salary")
    private Long insuranceSalary = 0L; // Mức lương làm căn cứ đóng BHXH

    @Builder.Default
    @Column(name = "responsibility_allowance")
    private Long responsibilityAllowance = 0L; // Phụ cấp trách nhiệm

    @Builder.Default
    @Column(name = "other_allowance")
    private Long otherAllowance = 0L; // Phụ cấp khác (xăng xe, ăn ca,...)

    @Column(name = "personal_email", length = 150)
    private String personalEmail;

    @Column(name = "phone_number", length = 15)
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
}
