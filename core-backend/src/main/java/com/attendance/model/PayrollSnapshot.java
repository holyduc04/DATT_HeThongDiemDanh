package com.attendance.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_snapshots", uniqueConstraints = {
        @UniqueConstraint(name = "uk_payroll_period_user", columnNames = {"period_id", "user_id"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayrollSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "period_id", nullable = false)
    private PayrollPeriod period;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "employee_code", nullable = false, length = 50)
    private String employeeCode;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "department")
    private String department;

    @Column(name = "base_salary", nullable = false)
    private Long baseSalary;

    @Column(name = "standard_days", nullable = false)
    private Integer standardDays;

    @Column(name = "paid_days", nullable = false)
    private Double paidDays;

    @Column(name = "late_days", nullable = false)
    private Integer lateDays;

    @Column(name = "early_leave_days", nullable = false)
    private Integer earlyLeaveDays;

    @Column(name = "absent_days", nullable = false)
    private Integer absentDays;

    @Column(name = "total_ot_hours", nullable = false)
    private Double totalOtHours;

    @Column(name = "ot_salary", nullable = false)
    private Long otSalary;

    @Column(name = "daily_rate", nullable = false)
    private Long dailyRate;

    @Column(name = "penalty_amount", nullable = false)
    private Long penaltyAmount;

    @Column(name = "actual_salary", nullable = false)
    private Long actualSalary;

    @Column(name = "final_salary", nullable = false)
    private Long finalSalary;

    @Column(name = "snapshot_metadata", columnDefinition = "JSON")
    private String snapshotMetadata;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
