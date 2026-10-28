package com.attendance.module.payroll.model;

import com.attendance.module.auth.model.User;

import com.attendance.enums.PayrollPeriodStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_periods", uniqueConstraints = {
        @UniqueConstraint(name = "uk_tenant_payroll_period", columnNames = {"`month`", "`year`"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayrollPeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @Column(name = "`month`", nullable = false)
    private Integer month;

    @Column(name = "`year`", nullable = false)
    private Integer year;

    @Column(name = "status", nullable = false, length = 30)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private PayrollPeriodStatus status = PayrollPeriodStatus.DRAFT;

    @Column(name = "total_employees", nullable = false)
    @Builder.Default
    private Integer totalEmployees = 0;

    @Column(name = "total_fund", nullable = false)
    @Builder.Default
    private Long totalFund = 0L;

    @Column(name = "total_penalty", nullable = false)
    @Builder.Default
    private Long totalPenalty = 0L;

    @Column(name = "locked_by_user_id")
    private Long lockedByUserId;

    @Column(name = "locked_by_name")
    private String lockedByName;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
