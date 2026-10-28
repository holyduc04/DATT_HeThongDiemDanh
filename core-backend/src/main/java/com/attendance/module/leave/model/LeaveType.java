package com.attendance.module.leave.model;

import com.attendance.enums.AccountStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.sql.Timestamp;

@Entity
@Table(name = "leave_types")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class LeaveType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "type_code", unique = true, nullable = false, length = 50)
    private String typeCode;

    @Column(name = "type_name", nullable = false)
    private String typeName;

    @Builder.Default
    @Column(name = "is_paid", nullable = false)
    private Boolean isPaid = true;

    @Builder.Default
    @Column(name = "salary_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal salaryRate = new BigDecimal("100.00");

    @Builder.Default
    @Column(name = "deduct_annual_leave", nullable = false)
    private Boolean deductAnnualLeave = false;

    @Builder.Default
    @Column(name = "requires_attachment", nullable = false)
    private Boolean requiresAttachment = false;

    @Column(name = "max_days_allowed")
    private Integer maxDaysAllowed;

    @Builder.Default
    @Column(name = "approval_tiers", nullable = false)
    private Integer approvalTiers = 1;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private AccountStatus status = AccountStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
