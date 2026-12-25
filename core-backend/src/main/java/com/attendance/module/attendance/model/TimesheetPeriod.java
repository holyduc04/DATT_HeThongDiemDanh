package com.attendance.module.attendance.model;

import com.attendance.enums.TimesheetPeriodStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "timesheet_periods", uniqueConstraints = {
        @UniqueConstraint(name = "uk_timesheet_period_tenant_month_year", columnNames = {"`month`", "`year`"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TimesheetPeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @Column(name = "`month`", nullable = false)
    private Integer month;

    @Column(name = "`year`", nullable = false)
    private Integer year;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private TimesheetPeriodStatus status = TimesheetPeriodStatus.OPEN;

    @Column(name = "current_revision", nullable = false)
    @Builder.Default
    private Integer currentRevision = 1;

    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    @Column(name = "locked_by")
    private Long lockedBy;

    @Column(name = "reopen_reason", length = 500)
    private String reopenReason;

    @Column(name = "reopen_case_id")
    private Long reopenCaseId;

    @Column(name = "reopen_pre_intake_id")
    private Long reopenPreIntakeId;

    @Column(name = "reopen_paid_revision_id")
    private Long reopenPaidRevisionId;

    @Column(name = "reopen_opened_by")
    private Long reopenOpenedBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
