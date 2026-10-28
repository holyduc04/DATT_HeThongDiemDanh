package com.attendance.module.attendance.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "timesheet_lines", uniqueConstraints = {
        @UniqueConstraint(name = "uk_timesheet_line_rev_user", columnNames = {"period_id", "revision_number", "user_id"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TimesheetLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "revision_number", nullable = false)
    @Builder.Default
    private Integer revisionNumber = 1;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "standard_hours", precision = 10, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal standardHours = BigDecimal.ZERO;

    @Column(name = "actual_hours", precision = 10, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal actualHours = BigDecimal.ZERO;

    @Column(name = "paid_hours", precision = 10, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal paidHours = BigDecimal.ZERO;

    @Column(name = "unpaid_hours", precision = 10, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal unpaidHours = BigDecimal.ZERO;

    @Column(name = "unpaid_leave_workdays", nullable = false)
    @Builder.Default
    private Integer unpaidLeaveWorkdays = 0;

    @Column(name = "nominal_workdays", nullable = false)
    @Builder.Default
    private Integer nominalWorkdays = 0;

    @Column(name = "late_minutes", nullable = false)
    @Builder.Default
    private Integer lateMinutes = 0;

    @Column(name = "early_minutes", nullable = false)
    @Builder.Default
    private Integer earlyMinutes = 0;

    @Column(name = "leave_days", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal leaveDays = BigDecimal.ZERO;

    @Column(name = "ot_hours", precision = 10, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal otHours = BigDecimal.ZERO;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
