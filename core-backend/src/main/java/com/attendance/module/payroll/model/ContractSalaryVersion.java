package com.attendance.module.payroll.model;

import com.attendance.enums.ContractSalaryVersionStatus;
import com.attendance.module.chatbot.engine.kg.GraphFacetEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@GraphFacetEntity(
        domain = "PAYROLL",
        facetKey = "contractSalaryRecord",
        requiredPermission = "payroll:read",
        effectiveFromColumn = "effective_date",
        orderByColumn = "effective_date",
        latestOnly = true
)
@Table(name = "contract_salary_versions", uniqueConstraints = {
        @UniqueConstraint(name = "uq_salary_ver_tenant_user_ver", columnNames = {"user_id", "version_number"})
}, indexes = {
        @Index(name = "idx_salary_ver_status", columnList = "user_id, status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ContractSalaryVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "version_number", nullable = false)
    @Builder.Default
    private Integer versionNumber = 1;

    @Column(name = "base_salary", precision = 15, scale = 2, nullable = false)
    private BigDecimal baseSalary;

    @Column(name = "insurance_salary", precision = 15, scale = 2)
    private BigDecimal insuranceSalary;

    @Column(name = "allowance", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal allowance = BigDecimal.ZERO;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private ContractSalaryVersionStatus status = ContractSalaryVersionStatus.ACTIVE;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "proposed_by")
    private Long proposedBy;

    @Column(name = "decision_reference", length = 255)
    private String decisionReference;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
