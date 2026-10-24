package com.attendance.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** An immutable-in-revision account of one person's one work date. */
@Entity
@Table(name = "timesheet_daily_lines", uniqueConstraints = {
        @UniqueConstraint(name = "uk_timesheet_daily_rev_user_date",
                columnNames = {"period_id", "revision_number", "user_id", "work_date"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TimesheetDailyLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "revision_number", nullable = false)
    private Integer revisionNumber;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "standard_hours", nullable = false, precision = 10, scale = 2)
    private BigDecimal standardHours;

    @Column(name = "actual_hours", nullable = false, precision = 10, scale = 2)
    private BigDecimal actualHours;

    @Column(name = "paid_hours", nullable = false, precision = 10, scale = 2)
    private BigDecimal paidHours;

    @Column(name = "unpaid_hours", nullable = false, precision = 10, scale = 2)
    private BigDecimal unpaidHours;

    @Column(name = "overtime_hours", nullable = false, precision = 10, scale = 2)
    private BigDecimal overtimeHours;

    @Column(name = "unpaid_leave_workday", nullable = false)
    private Boolean unpaidLeaveWorkday;

    @Column(name = "late_minutes", nullable = false)
    private Integer lateMinutes;

    @Column(name = "early_minutes", nullable = false)
    private Integer earlyMinutes;

    @Column(name = "source_status", nullable = false, length = 32)
    private String sourceStatus;

    @Column(name = "source_reference", length = 1000)
    private String sourceReference;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
