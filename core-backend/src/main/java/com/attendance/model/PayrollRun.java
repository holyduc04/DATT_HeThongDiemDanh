package com.attendance.model;

import com.attendance.enums.PayrollRunStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_runs", uniqueConstraints = {
        @UniqueConstraint(name = "uk_payroll_run_period_type_no", columnNames = {"tenant_id", "timesheet_period_id", "run_type", "run_no"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "timesheet_period_id", nullable = false)
    private Long timesheetPeriodId;

    @Column(name = "run_type", length = 24, nullable = false)
    @Builder.Default
    private String runType = "REGULAR"; // REGULAR, ADJUSTMENT

    @Column(name = "run_no", nullable = false)
    @Builder.Default
    private Integer runNo = 1;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private PayrollRunStatus status = PayrollRunStatus.OPEN;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
