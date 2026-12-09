package com.attendance.module.payroll.service;

import com.attendance.module.auth.model.Branch;

import com.attendance.enums.ContractSalaryVersionStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** Resolves only approved, date-effective compensation inputs for a payroll period. */
@Service
@RequiredArgsConstructor
public class CompensationPolicyService {
    private final ContractSalaryVersionRepository salaryVersions;
    private final JdbcTemplate jdbc;

    public record Compensation(Long salaryVersionId, Long allowanceRuleId, Long insuranceRuleId,
            Long branchWageRuleId, Long insuranceEnrollmentId, Long assignmentVersionId,
            BigDecimal baseSalary, BigDecimal allowance, BigDecimal insuranceBasis,
            BigDecimal employeeInsurance, BigDecimal employerInsurance) {}

    @Transactional(readOnly = true)
    public Compensation resolve(User user, LocalDate periodDate) {
        LocalDate firstDay = periodDate.withDayOfMonth(1);
        Compensation first = resolveAt(user, firstDay);
        Compensation last = resolveAt(user, periodDate);
        if (!first.salaryVersionId().equals(last.salaryVersionId())
                || !first.allowanceRuleId().equals(last.allowanceRuleId())
                || !first.insuranceRuleId().equals(last.insuranceRuleId())
                || !first.branchWageRuleId().equals(last.branchWageRuleId())
                || !first.insuranceEnrollmentId().equals(last.insuranceEnrollmentId())
                || !first.assignmentVersionId().equals(last.assignmentVersionId())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Có thay đổi lương, chức danh hoặc bảo hiểm giữa kỳ; cần lập điều chỉnh lương theo từng giai đoạn");
        }
        return last;
    }

    public Compensation resolveAt(User user, LocalDate periodDate) {
        ContractSalaryVersion salary = salaryVersions.findEffectiveApproved(user.getId(), periodDate).stream().findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Nhân viên chưa có quyết định lương được duyệt có hiệu lực trong kỳ"));
        if (salary.getApprovedBy() == null || salary.getApprovedAt() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Quyết định lương chưa có thông tin phê duyệt");
        }
        List<Assignment> assignments = jdbc.query("""
                SELECT id, role_id, role_level, branch_id, domain FROM employment_assignment_versions
                WHERE user_id = ? AND effective_from <= ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                ORDER BY effective_from DESC LIMIT 2
                """, (rs, row) -> new Assignment(rs.getLong(1), rs.getLong(2), rs.getInt(3),
                        rs.getLong(4), rs.getString(5)),
                user.getId(), periodDate, periodDate);
        if (assignments.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Nhân viên chưa có lịch sử phân công vai trò và chi nhánh cho kỳ lương");
        }
        Assignment assignment = assignments.get(0);
        List<AllowanceRule> allowances = jdbc.query("""
                SELECT id, monthly_amount, included_in_insurance_basis
                FROM role_compensation_policies
                WHERE role_id = ? AND role_level = ? AND domain = ? AND effective_from <= ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                ORDER BY effective_from DESC LIMIT 2
                """, (rs, row) -> new AllowanceRule(rs.getLong(1), rs.getBigDecimal(2), rs.getBoolean(3)),
                assignment.roleId, assignment.roleLevel, assignment.domain, periodDate, periodDate);
        if (allowances.isEmpty()) {
            allowances = jdbc.query("""
                    SELECT id, monthly_amount, included_in_insurance_basis
                    FROM role_compensation_policies
                    WHERE role_id = ? AND role_level = ? AND domain = 'ALL' AND effective_from <= ?
                      AND (effective_to IS NULL OR effective_to >= ?)
                    ORDER BY effective_from DESC LIMIT 2
                    """, (rs, row) -> new AllowanceRule(rs.getLong(1), rs.getBigDecimal(2), rs.getBoolean(3)),
                    assignment.roleId, assignment.roleLevel, periodDate, periodDate);
        }
        if (allowances.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần đúng một quy định phụ cấp theo vai trò hệ thống có hiệu lực trong kỳ");
        }
        List<InsuranceRule> insurance = jdbc.query("""
                SELECT id, employee_social_rate, employee_health_rate, employee_unemployment_rate,
                       employer_social_rate, employer_health_rate, employer_unemployment_rate,
                       social_health_maximum_basis
                FROM statutory_insurance_rules
                WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                ORDER BY effective_from DESC LIMIT 2
                """, (rs, row) -> new InsuranceRule(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7),
                        rs.getBigDecimal(8)), periodDate, periodDate);
        if (insurance.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần đúng một quy định bảo hiểm đã đối chiếu văn bản pháp luật có hiệu lực trong kỳ");
        }
        List<BranchWageRule> wageRules = jdbc.query("""
                SELECT id, minimum_monthly_wage, unemployment_maximum_basis
                FROM branch_wage_rules
                WHERE branch_id = ? AND effective_from <= ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                ORDER BY effective_from DESC LIMIT 2
                """, (rs, row) -> new BranchWageRule(rs.getLong(1), rs.getBigDecimal(2),
                        rs.getBigDecimal(3)), assignment.branchId, periodDate, periodDate);
        if (wageRules.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chi nhánh chưa có quy định lương tối thiểu vùng có hiệu lực trong kỳ");
        }
        List<Enrollment> enrollments = jdbc.query("""
                SELECT id, social_insurance, health_insurance, unemployment_insurance
                FROM employee_insurance_enrollments
                WHERE user_id = ? AND effective_from <= ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                ORDER BY effective_from DESC LIMIT 2
                """, (rs, row) -> new Enrollment(rs.getLong(1), rs.getBoolean(2),
                        rs.getBoolean(3), rs.getBoolean(4)), user.getId(), periodDate, periodDate);
        if (enrollments.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Nhân viên chưa có hồ sơ tham gia bảo hiểm được phê duyệt có hiệu lực trong kỳ");
        }
        AllowanceRule allowance = allowances.get(0);
        InsuranceRule rule = insurance.get(0);
        BranchWageRule wageRule = wageRules.get(0);
        Enrollment enrollment = enrollments.get(0);
        BigDecimal base = salary.getBaseSalary();
        BigDecimal insuranceBasis = base.add(allowance.includedInInsuranceBasis ? allowance.amount : BigDecimal.ZERO);
        insuranceBasis = insuranceBasis.max(wageRule.minimumMonthlyWage);
        BigDecimal socialHealthBasis = insuranceBasis.min(rule.socialHealthMaxBasis);
        BigDecimal unemploymentBasis = insuranceBasis.min(wageRule.unemploymentMaxBasis);
        BigDecimal employee = contribution(socialHealthBasis,
                activeRate(enrollment.social, rule.employeeSocialRate)
                        .add(activeRate(enrollment.health, rule.employeeHealthRate)))
                .add(contribution(unemploymentBasis,
                        activeRate(enrollment.unemployment, rule.employeeUnemploymentRate)));
        BigDecimal employer = contribution(socialHealthBasis,
                activeRate(enrollment.social, rule.employerSocialRate)
                        .add(activeRate(enrollment.health, rule.employerHealthRate)))
                .add(contribution(unemploymentBasis,
                        activeRate(enrollment.unemployment, rule.employerUnemploymentRate)));
        return new Compensation(salary.getId(), allowance.id, rule.id, wageRule.id, enrollment.id,
                assignment.id,
                base, allowance.amount,
                insuranceBasis, employee, employer);
    }

    private BigDecimal activeRate(boolean enrolled, BigDecimal rate) {
        return enrolled ? rate : BigDecimal.ZERO;
    }

    private BigDecimal contribution(BigDecimal basis, BigDecimal rate) {
        return basis.multiply(rate).setScale(0, RoundingMode.HALF_UP);
    }

    private record AllowanceRule(Long id, BigDecimal amount, boolean includedInInsuranceBasis) {}
    private record InsuranceRule(Long id, BigDecimal employeeSocialRate, BigDecimal employeeHealthRate,
            BigDecimal employeeUnemploymentRate, BigDecimal employerSocialRate, BigDecimal employerHealthRate,
            BigDecimal employerUnemploymentRate, BigDecimal socialHealthMaxBasis) {}
    private record BranchWageRule(Long id, BigDecimal minimumMonthlyWage, BigDecimal unemploymentMaxBasis) {}
    private record Enrollment(Long id, boolean social, boolean health, boolean unemployment) {}
    private record Assignment(Long id, Long roleId, int roleLevel, Long branchId, String domain) {}
}
