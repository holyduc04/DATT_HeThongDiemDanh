package com.attendance.module.payroll.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_lines", uniqueConstraints = {
        @UniqueConstraint(name = "uk_payroll_line_rev_user", columnNames = {"payroll_revision_id", "user_id"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    @Column(name = "payroll_revision_id", nullable = false)
    private Long payrollRevisionId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "base_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal baseSalary = BigDecimal.ZERO;

    @Column(name = "allowance", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal allowance = BigDecimal.ZERO;

    @Column(name = "ot_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal otSalary = BigDecimal.ZERO;

    @Column(name = "deductions", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal deductions = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "advance_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal advanceAmount = BigDecimal.ZERO;

    @Column(name = "net_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal netSalary = BigDecimal.ZERO;

    @Column(name = "salary_version_id")
    private Long salaryVersionId;

    @Column(name = "allowance_rule_id")
    private Long allowanceRuleId;

    @Column(name = "allowance_note", length = 255)
    private String allowanceNote;

    @Column(name = "branch_wage_rule_id")
    private Long branchWageRuleId;

    @Column(name = "insurance_enrollment_id")
    private Long insuranceEnrollmentId;

    @Column(name = "insurance_declaration_id")
    private Long insuranceDeclarationId;

    @Column(name = "assignment_version_id")
    private Long assignmentVersionId;

    @Column(name = "insurance_rule_id")
    private Long insuranceRuleId;

    @Builder.Default
    @Column(name = "insurance_basis", precision = 15, scale = 2, nullable = false)
    private BigDecimal insuranceBasis = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "employee_insurance", precision = 15, scale = 2, nullable = false)
    private BigDecimal employeeInsurance = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "employer_insurance", precision = 15, scale = 2, nullable = false)
    private BigDecimal employerInsurance = BigDecimal.ZERO;

    @Column(name = "currency", length = 10, nullable = false)
    @Builder.Default
    private String currency = "VND";

    @Column(name = "policy_input_sha256", length = 64)
    private String policyInputSha256;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
