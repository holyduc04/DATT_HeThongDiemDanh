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
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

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
                || !Objects.equals(first.allowanceRuleId(), last.allowanceRuleId())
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
        if (allowances.size() > 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Có nhiều hơn một quy định phụ cấp theo vai trò hệ thống chồng chéo hiệu lực trong kỳ");
        }
        // Tháng/ngày chưa có quy định phụ cấp áp dụng -> không tính phụ cấp (0 đ), ghi chú "Không áp dụng"
        AllowanceRule allowance = allowances.isEmpty()
                ? new AllowanceRule(null, BigDecimal.ZERO, false)
                : allowances.get(0);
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
        InsuranceRule rule = insurance.get(0);
        BranchWageRule wageRule = wageRules.get(0);
        Enrollment enrollment = enrollments.get(0);
        return computeCompensation(salary.getId(), salary.getBaseSalary(), allowance, rule, wageRule, enrollment, assignment);
    }

    /**
     * Nạp lô (Batch Preload) toàn bộ 6 bảng quy chuẩn lương/phụ cấp/bảo hiểm trong khoảng {@code [periodStart, periodEnd]}
     * cho danh sách {@code userIds} bằng đúng 6 câu SQL duy nhất (thay vì ~5.500 câu N*D*3 khi tính lương kỳ).
     * Giữ nguyên 100% logic kiểm lỗi và công thức làm tròn của {@link #resolveAt(User, LocalDate)}.
     */
    @Transactional(readOnly = true)
    public PeriodResolver preloadPeriod(Collection<Long> userIds, LocalDate periodStart, LocalDate periodEnd) {
        if (userIds == null || userIds.isEmpty() || periodStart == null || periodEnd == null || jdbc == null) {
            return null;
        }
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return null;
        }
        String placeholders = String.join(", ", Collections.nCopies(ids.size(), "?"));
        Date sqlStart = Date.valueOf(periodStart);
        Date sqlEnd = Date.valueOf(periodEnd);

        // 1. contract_salary_versions
        List<Object> salParams = new ArrayList<>(ids);
        salParams.add(sqlEnd);
        Map<Long, List<SalaryRow>> salariesByUser = new HashMap<>();
        jdbc.query(
                "SELECT id, user_id, base_salary, effective_date, version_number, approved_by, approved_at "
                        + "FROM contract_salary_versions "
                        + "WHERE user_id IN (" + placeholders + ") AND status IN ('ACTIVE', 'SUPERSEDED') "
                        + "AND effective_date <= ? ORDER BY effective_date DESC, version_number DESC",
                (rs, row) -> new SalaryRow(
                        rs.getLong("id"),
                        rs.getLong("user_id"),
                        rs.getBigDecimal("base_salary"),
                        rs.getDate("effective_date").toLocalDate(),
                        rs.getObject("approved_by") != null,
                        rs.getObject("approved_at") != null),
                salParams.toArray()
        ).forEach(r -> salariesByUser.computeIfAbsent(r.userId(), k -> new ArrayList<>()).add(r));

        // 2. employment_assignment_versions
        List<Object> assignParams = new ArrayList<>(ids);
        assignParams.add(sqlEnd);
        assignParams.add(sqlStart);
        Map<Long, List<AssignmentRow>> assignmentsByUser = new HashMap<>();
        jdbc.query(
                "SELECT id, user_id, role_id, role_level, branch_id, domain, effective_from, effective_to "
                        + "FROM employment_assignment_versions "
                        + "WHERE user_id IN (" + placeholders + ") AND effective_from <= ? "
                        + "AND (effective_to IS NULL OR effective_to >= ?) ORDER BY effective_from DESC",
                (rs, row) -> new AssignmentRow(
                        rs.getLong("id"),
                        rs.getLong("user_id"),
                        rs.getLong("role_id"),
                        rs.getInt("role_level"),
                        rs.getLong("branch_id"),
                        rs.getString("domain"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                assignParams.toArray()
        ).forEach(r -> assignmentsByUser.computeIfAbsent(r.userId(), k -> new ArrayList<>()).add(r));

        // 3. role_compensation_policies
        List<AllowanceRow> allAllowances = jdbc.query(
                "SELECT id, role_id, role_level, domain, monthly_amount, included_in_insurance_basis, effective_from, effective_to "
                        + "FROM role_compensation_policies "
                        + "WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?) "
                        + "ORDER BY effective_from DESC",
                (rs, row) -> new AllowanceRow(
                        rs.getLong("id"),
                        rs.getLong("role_id"),
                        rs.getInt("role_level"),
                        rs.getString("domain"),
                        rs.getBigDecimal("monthly_amount"),
                        rs.getBoolean("included_in_insurance_basis"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                sqlEnd, sqlStart);

        // 4. statutory_insurance_rules
        List<InsuranceRow> allInsuranceRules = jdbc.query(
                "SELECT id, employee_social_rate, employee_health_rate, employee_unemployment_rate, "
                        + "employer_social_rate, employer_health_rate, employer_unemployment_rate, "
                        + "social_health_maximum_basis, effective_from, effective_to "
                        + "FROM statutory_insurance_rules "
                        + "WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?) "
                        + "ORDER BY effective_from DESC",
                (rs, row) -> new InsuranceRow(
                        rs.getLong("id"),
                        rs.getBigDecimal("employee_social_rate"),
                        rs.getBigDecimal("employee_health_rate"),
                        rs.getBigDecimal("employee_unemployment_rate"),
                        rs.getBigDecimal("employer_social_rate"),
                        rs.getBigDecimal("employer_health_rate"),
                        rs.getBigDecimal("employer_unemployment_rate"),
                        rs.getBigDecimal("social_health_maximum_basis"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                sqlEnd, sqlStart);

        // 5. branch_wage_rules
        Map<Long, List<BranchWageRow>> wageRulesByBranch = new HashMap<>();
        jdbc.query(
                "SELECT id, branch_id, minimum_monthly_wage, unemployment_maximum_basis, effective_from, effective_to "
                        + "FROM branch_wage_rules "
                        + "WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?) "
                        + "ORDER BY effective_from DESC",
                (rs, row) -> new BranchWageRow(
                        rs.getLong("id"),
                        rs.getLong("branch_id"),
                        rs.getBigDecimal("minimum_monthly_wage"),
                        rs.getBigDecimal("unemployment_maximum_basis"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                sqlEnd, sqlStart
        ).forEach(r -> wageRulesByBranch.computeIfAbsent(r.branchId(), k -> new ArrayList<>()).add(r));

        // 6. employee_insurance_enrollments
        List<Object> enrParams = new ArrayList<>(ids);
        enrParams.add(sqlEnd);
        enrParams.add(sqlStart);
        Map<Long, List<EnrollmentRow>> enrollmentsByUser = new HashMap<>();
        jdbc.query(
                "SELECT id, user_id, social_insurance, health_insurance, unemployment_insurance, effective_from, effective_to "
                        + "FROM employee_insurance_enrollments "
                        + "WHERE user_id IN (" + placeholders + ") AND effective_from <= ? "
                        + "AND (effective_to IS NULL OR effective_to >= ?) ORDER BY effective_from DESC",
                (rs, row) -> new EnrollmentRow(
                        rs.getLong("id"),
                        rs.getLong("user_id"),
                        rs.getBoolean("social_insurance"),
                        rs.getBoolean("health_insurance"),
                        rs.getBoolean("unemployment_insurance"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                enrParams.toArray()
        ).forEach(r -> enrollmentsByUser.computeIfAbsent(r.userId(), k -> new ArrayList<>()).add(r));

        return new PeriodResolver(
                salariesByUser, assignmentsByUser, allAllowances,
                allInsuranceRules, wageRulesByBranch, enrollmentsByUser);
    }

    public final class PeriodResolver {
        private final Map<Long, List<SalaryRow>> salariesByUser;
        private final Map<Long, List<AssignmentRow>> assignmentsByUser;
        private final List<AllowanceRow> allAllowances;
        private final List<InsuranceRow> allInsuranceRules;
        private final Map<Long, List<BranchWageRow>> wageRulesByBranch;
        private final Map<Long, List<EnrollmentRow>> enrollmentsByUser;
        private final Map<String, Compensation> cache = new HashMap<>();

        private PeriodResolver(
                Map<Long, List<SalaryRow>> salariesByUser,
                Map<Long, List<AssignmentRow>> assignmentsByUser,
                List<AllowanceRow> allAllowances,
                List<InsuranceRow> allInsuranceRules,
                Map<Long, List<BranchWageRow>> wageRulesByBranch,
                Map<Long, List<EnrollmentRow>> enrollmentsByUser) {
            this.salariesByUser = salariesByUser;
            this.assignmentsByUser = assignmentsByUser;
            this.allAllowances = allAllowances;
            this.allInsuranceRules = allInsuranceRules;
            this.wageRulesByBranch = wageRulesByBranch;
            this.enrollmentsByUser = enrollmentsByUser;
        }

        public Compensation resolveAt(User user, LocalDate periodDate) {
            Long userId = user.getId();
            String cacheKey = userId + "|" + periodDate;
            Compensation cached = cache.get(cacheKey);
            if (cached != null) {
                return cached;
            }
            SalaryRow salary = salariesByUser.getOrDefault(userId, List.of()).stream()
                    .filter(s -> !s.effectiveDate().isAfter(periodDate))
                    .findFirst()
                    .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                            "Nhân viên chưa có quyết định lương được duyệt có hiệu lực trong kỳ"));
            if (!salary.hasApprovedBy() || !salary.hasApprovedAt()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Quyết định lương chưa có thông tin phê duyệt");
            }
            List<AssignmentRow> assignments = assignmentsByUser.getOrDefault(userId, List.of()).stream()
                    .filter(a -> isActiveOn(a.effectiveFrom(), a.effectiveTo(), periodDate))
                    .limit(2)
                    .toList();
            if (assignments.size() != 1) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Nhân viên chưa có lịch sử phân công vai trò và chi nhánh cho kỳ lương");
            }
            AssignmentRow aRow = assignments.get(0);
            Assignment assignment = new Assignment(aRow.id(), aRow.roleId(), aRow.roleLevel(), aRow.branchId(), aRow.domain());

            List<AllowanceRow> allowances = allAllowances.stream()
                    .filter(r -> r.roleId().equals(assignment.roleId)
                            && r.roleLevel() == assignment.roleLevel
                            && Objects.equals(r.domain(), assignment.domain)
                            && isActiveOn(r.effectiveFrom(), r.effectiveTo(), periodDate))
                    .limit(2)
                    .toList();
            if (allowances.isEmpty()) {
                allowances = allAllowances.stream()
                        .filter(r -> r.roleId().equals(assignment.roleId)
                                && r.roleLevel() == assignment.roleLevel
                                && "ALL".equals(r.domain())
                                && isActiveOn(r.effectiveFrom(), r.effectiveTo(), periodDate))
                        .limit(2)
                        .toList();
            }
            if (allowances.size() > 1) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Có nhiều hơn một quy định phụ cấp theo vai trò hệ thống chồng chéo hiệu lực trong kỳ");
            }
            AllowanceRule allowance = allowances.isEmpty()
                    ? new AllowanceRule(null, BigDecimal.ZERO, false)
                    : new AllowanceRule(allowances.get(0).id(), allowances.get(0).amount(), allowances.get(0).includedInInsuranceBasis());

            List<InsuranceRow> insRows = allInsuranceRules.stream()
                    .filter(r -> isActiveOn(r.effectiveFrom(), r.effectiveTo(), periodDate))
                    .limit(2)
                    .toList();
            if (insRows.size() != 1) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Cần đúng một quy định bảo hiểm đã đối chiếu văn bản pháp luật có hiệu lực trong kỳ");
            }
            InsuranceRow ir = insRows.get(0);
            InsuranceRule rule = new InsuranceRule(ir.id(), ir.employeeSocialRate(), ir.employeeHealthRate(),
                    ir.employeeUnemploymentRate(), ir.employerSocialRate(), ir.employerHealthRate(),
                    ir.employerUnemploymentRate(), ir.socialHealthMaxBasis());

            List<BranchWageRow> bwRows = wageRulesByBranch.getOrDefault(assignment.branchId, List.of()).stream()
                    .filter(r -> isActiveOn(r.effectiveFrom(), r.effectiveTo(), periodDate))
                    .limit(2)
                    .toList();
            if (bwRows.size() != 1) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chi nhánh chưa có quy định lương tối thiểu vùng có hiệu lực trong kỳ");
            }
            BranchWageRow bwr = bwRows.get(0);
            BranchWageRule wageRule = new BranchWageRule(bwr.id(), bwr.minimumMonthlyWage(), bwr.unemploymentMaxBasis());

            List<EnrollmentRow> enrRows = enrollmentsByUser.getOrDefault(userId, List.of()).stream()
                    .filter(r -> isActiveOn(r.effectiveFrom(), r.effectiveTo(), periodDate))
                    .limit(2)
                    .toList();
            if (enrRows.size() != 1) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Nhân viên chưa có hồ sơ tham gia bảo hiểm được phê duyệt có hiệu lực trong kỳ");
            }
            EnrollmentRow er = enrRows.get(0);
            Enrollment enrollment = new Enrollment(er.id(), er.social(), er.health(), er.unemployment());

            Compensation result = computeCompensation(
                    salary.id(), salary.baseSalary(), allowance, rule, wageRule, enrollment, assignment);
            cache.put(cacheKey, result);
            return result;
        }
    }

    private static boolean isActiveOn(LocalDate from, LocalDate to, LocalDate date) {
        return from != null && !from.isAfter(date) && (to == null || !to.isBefore(date));
    }

    private Compensation computeCompensation(
            Long salaryVersionId,
            BigDecimal base,
            AllowanceRule allowance,
            InsuranceRule rule,
            BranchWageRule wageRule,
            Enrollment enrollment,
            Assignment assignment) {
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
        return new Compensation(salaryVersionId, allowance.id, rule.id, wageRule.id, enrollment.id,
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

    private record SalaryRow(Long id, Long userId, BigDecimal baseSalary, LocalDate effectiveDate,
            boolean hasApprovedBy, boolean hasApprovedAt) {}
    private record AssignmentRow(Long id, Long userId, Long roleId, int roleLevel, Long branchId, String domain,
            LocalDate effectiveFrom, LocalDate effectiveTo) {}
    private record AllowanceRow(Long id, Long roleId, int roleLevel, String domain, BigDecimal amount,
            boolean includedInInsuranceBasis, LocalDate effectiveFrom, LocalDate effectiveTo) {}
    private record InsuranceRow(Long id, BigDecimal employeeSocialRate, BigDecimal employeeHealthRate,
            BigDecimal employeeUnemploymentRate, BigDecimal employerSocialRate, BigDecimal employerHealthRate,
            BigDecimal employerUnemploymentRate, BigDecimal socialHealthMaxBasis,
            LocalDate effectiveFrom, LocalDate effectiveTo) {}
    private record BranchWageRow(Long id, Long branchId, BigDecimal minimumMonthlyWage, BigDecimal unemploymentMaxBasis,
            LocalDate effectiveFrom, LocalDate effectiveTo) {}
    private record EnrollmentRow(Long id, Long userId, boolean social, boolean health, boolean unemployment,
            LocalDate effectiveFrom, LocalDate effectiveTo) {}
}
