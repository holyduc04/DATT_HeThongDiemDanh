package com.attendance.model;

import com.attendance.enums.TimesheetRevisionStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "timesheet_revisions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_timesheet_rev_period_rev", columnNames = {"tenant_id", "period_id", "revision_number"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TimesheetRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "period_id", nullable = false)
    private Long periodId;

    @Column(name = "revision_number", nullable = false)
    private Integer revisionNumber;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private TimesheetRevisionStatus status = TimesheetRevisionStatus.DRAFT;

    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    @Column(name = "locked_by")
    private Long lockedBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
