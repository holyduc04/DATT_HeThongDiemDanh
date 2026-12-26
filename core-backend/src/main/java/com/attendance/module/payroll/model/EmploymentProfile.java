package com.attendance.module.payroll.model;

import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.WorkScheduleMode;
import com.attendance.module.chatbot.engine.kg.GraphFacetEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@GraphFacetEntity(
        domain = "PAYROLL",
        facetKey = "employmentProfile",
        requiredPermission = "payroll:read",
        orderByColumn = "id",
        latestOnly = true
)
@Table(name = "employment_profiles", uniqueConstraints = {
        @UniqueConstraint(name = "uq_emp_profile_tenant_user", columnNames = {"user_id"})
}, indexes = {
        @Index(name = "idx_emp_profile_status", columnList = "employment_status"),
        @Index(name = "idx_emp_profile_user", columnList = "user_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmploymentProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "employment_status", length = 32, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private EmploymentStatus employmentStatus = EmploymentStatus.ACTIVE;

    @Column(name = "work_schedule_mode", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private WorkScheduleMode workScheduleMode = WorkScheduleMode.STANDARD_FIXED;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    // V21 backfilled start_date with the migration date for legacy accounts.
    // Annual leave must use an independently verified date and work category.
    @Column(name = "annual_leave_service_start_date")
    private LocalDate annualLeaveServiceStartDate;

    @Column(name = "annual_leave_category", length = 24)
    private String annualLeaveCategory;

    @Column(name = "annual_leave_basis", length = 500)
    private String annualLeaveBasis;

    @Column(name = "annual_leave_verified_by")
    private Long annualLeaveVerifiedBy;

    @Column(name = "annual_leave_verified_at")
    private LocalDateTime annualLeaveVerifiedAt;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "probation_end_date")
    private LocalDate probationEndDate;

    @Column(name = "ess_access_until")
    private LocalDateTime essAccessUntil;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
