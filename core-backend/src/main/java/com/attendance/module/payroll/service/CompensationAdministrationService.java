package com.attendance.module.payroll.service;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.JobTitle;

import com.attendance.enums.ContractSalaryVersionStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CompensationAdministrationService {
    private final JdbcTemplate jdbc;
    private final ContractSalaryVersionRepository salaryVersions;
    private final UserRepository users;
    private final JobTitleRepository jobTitles;
    private final CompensationPolicyService compensationPolicies;

    public record SalaryProposal(BigDecimal baseSalary, LocalDate effectiveDate, String decisionReference) {}
    public record AllowancePolicy(Long jobTitleId, String domain, BigDecimal monthlyAmount,
            LocalDate effectiveFrom, String decisionReference) {
        public AllowancePolicy(Long jobTitleId, BigDecimal monthlyAmount,
                LocalDate effectiveFrom, String decisionReference) {
            this(jobTitleId, "ALL", monthlyAmount, effectiveFrom, decisionReference);
        }
    }
    public record AllowanceRuleView(Long id, Long jobTitleId, String domain, BigDecimal monthlyAmount,
            boolean includedInInsuranceBasis, LocalDate effectiveFrom, LocalDate effectiveTo,
            String decisionReference, String legalReference, Long approvedBy) {}
    public record InsuranceRuleView(Long id, LocalDate effectiveFrom, LocalDate effectiveTo,
            BigDecimal employeeSocialRate, BigDecimal employeeHealthRate, BigDecimal employeeUnemploymentRate,
            BigDecimal employerSocialRate, BigDecimal employerHealthRate, BigDecimal employerUnemploymentRate,
            BigDecimal socialHealthMaximumBasis, String legalReference, Long approvedBy) {}
    public record BranchWageRuleView(Long id, Long branchId, LocalDate effectiveFrom,
            LocalDate effectiveTo, BigDecimal minimumMonthlyWage,
            BigDecimal unemploymentMaximumBasis, String legalReference, Long approvedBy) {}
    public enum ContractKind { LABOR_CONTRACT, SEPARATE_PROBATION }
    public enum Citizenship { VIETNAMESE, FOREIGN }
    public record InsuranceEnrollment(Long userId, LocalDate effectiveFrom,
            ContractKind contractKind, Citizenship citizenship, boolean pensionRecipient,
            LocalDate contractStartDate, LocalDate contractEndDate,
            String contractReference) {}
    public record InsuranceEnrollmentView(Long id, Long userId, LocalDate effectiveFrom,
            LocalDate effectiveTo, ContractKind contractKind, Citizenship citizenship,
            boolean pensionRecipient, LocalDate contractStartDate, LocalDate contractEndDate,
            boolean socialInsurance, boolean healthInsurance,
            boolean unemploymentInsurance, String contractReference, String legalReference,
            Long approvedBy) {}
    public record PayrollSlipView(Integer year, Integer month, Long revisionId,
            BigDecimal baseSalary, BigDecimal allowance, BigDecimal overtimeSalary,
            BigDecimal deductions, BigDecimal employeeInsurance, BigDecimal netSalary,
            String state) {}
    public record InsuranceDeclarationRequest(Integer year, Integer month,
            LocalDate basisEffectiveDate, String declarationReference) {}
    public record InsuranceDeclarationView(Long id, Long userId, Integer year, Integer month,
            Integer versionNumber, LocalDate basisEffectiveDate, BigDecimal insuranceBasis,
            BigDecimal employeeInsurance, BigDecimal employerInsurance, Long salaryVersionId,
            Long allowanceRuleId, Long assignmentVersionId, Long insuranceRuleId,
            Long branchWageRuleId, Long insuranceEnrollmentId, String declarationReference,
            Long approvedBy) {}

    @Transactional
    public InsuranceDeclarationView declareInsuranceMonth(Long userId, InsuranceDeclarationRequest p, User approver) {
        User employee = users.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (p == null || p.year() == null || p.month() == null || p.month() < 1 || p.month() > 12
                || p.basisEffectiveDate() == null || blank(p.declarationReference())
                || p.basisEffectiveDate().getYear() != p.year()
                || p.basisEffectiveDate().getMonthValue() != p.month()) {
            throw invalid("Cần kỳ, ngày căn cứ trong kỳ và số hồ sơ kê khai hợp lệ");
        }
        lockPolicyPublication();
        CompensationPolicyService.Compensation source = compensationPolicies.resolveAt(employee, p.basisEffectiveDate());
        Integer version = jdbc.queryForObject("""
                SELECT COALESCE(MAX(version_number), 0) + 1 FROM insurance_monthly_declarations
                WHERE user_id = ? AND payroll_year = ? AND payroll_month = ?
                """, Integer.class, userId, p.year(), p.month());
        jdbc.update("""
                INSERT INTO insurance_monthly_declarations
                  (user_id, payroll_year, payroll_month, version_number, basis_effective_date,
                   insurance_basis, employee_insurance, employer_insurance, salary_version_id,
                   allowance_rule_id, assignment_version_id, insurance_rule_id,
                   branch_wage_rule_id, insurance_enrollment_id, declaration_reference, approved_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, userId, p.year(), p.month(), version, p.basisEffectiveDate(),
                source.insuranceBasis(), source.employeeInsurance(), source.employerInsurance(),
                source.salaryVersionId(), source.allowanceRuleId(), source.assignmentVersionId(),
                source.insuranceRuleId(), source.branchWageRuleId(), source.insuranceEnrollmentId(),
                p.declarationReference().trim(), approver.getId());
        return insuranceDeclarations(userId, p.year(), p.month()).get(0);
    }

    public List<InsuranceDeclarationView> insuranceDeclarations(Long userId, Integer year, Integer month) {
        return jdbc.query("""
                SELECT id, user_id, payroll_year, payroll_month, version_number,
                       basis_effective_date, insurance_basis, employee_insurance,
                       employer_insurance, salary_version_id, allowance_rule_id,
                       assignment_version_id, insurance_rule_id, branch_wage_rule_id,
                       insurance_enrollment_id, declaration_reference, approved_by
                FROM insurance_monthly_declarations
                WHERE user_id = ? AND payroll_year = ? AND payroll_month = ?
                ORDER BY version_number DESC
                """, (rs, row) -> new InsuranceDeclarationView(rs.getLong(1), rs.getLong(2),
                        rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getDate(6).toLocalDate(),
                        rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                        rs.getLong(10), rs.getLong(11), rs.getLong(12), rs.getLong(13),
                        rs.getLong(14), rs.getLong(15), rs.getString(16), rs.getLong(17)),
                userId, year, month);
    }

    public List<PayrollSlipView> approvedPayrollSlips(Long userId) {
        return jdbc.query("""
                SELECT t.`year`, t.`month`, r.id, l.base_salary, l.allowance,
                       l.ot_salary, l.deductions, l.employee_insurance, l.net_salary, r.state
                FROM payroll_lines l
                JOIN payroll_revisions r ON r.id = l.payroll_revision_id
                JOIN payroll_runs run ON run.id = r.run_id
                JOIN timesheet_periods t ON t.id = run.timesheet_period_id
                WHERE l.user_id = ? AND r.state IN ('APPROVED', 'PAID')
                  AND NOT EXISTS (
                    SELECT 1 FROM payroll_revisions newer
                    WHERE newer.run_id = r.run_id AND newer.revision_number > r.revision_number
                      AND newer.state IN ('APPROVED', 'PAID'))
                ORDER BY t.`year` DESC, t.`month` DESC, r.id DESC
                """, (rs, row) -> new PayrollSlipView(rs.getInt(1), rs.getInt(2), rs.getLong(3),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                        rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                        rs.getString(10)), userId);
    }

    @Transactional
    public ContractSalaryVersion proposeSalary(Long userId, SalaryProposal request, User proposer) {
        users.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (request == null || request.baseSalary() == null || request.baseSalary().signum() <= 0
                || request.effectiveDate() == null || blank(request.decisionReference())) {
            throw invalid("Lương, ngày hiệu lực và số quyết định là bắt buộc");
        }
        jdbc.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, userId);
        List<ContractSalaryVersion> existing = salaryVersions.findByUserIdOrderByVersionNumberDesc(userId);
        if (existing.stream().anyMatch(v -> v.getEffectiveDate().equals(request.effectiveDate())
                && v.getStatus() != ContractSalaryVersionStatus.CANCELLED)) {
            throw invalid("Đã có quyết định lương cho ngày hiệu lực này");
        }
        int nextVersion = existing.isEmpty() ? 1 : existing.get(0).getVersionNumber() + 1;
        return salaryVersions.save(ContractSalaryVersion.builder()
                .userId(userId).versionNumber(nextVersion).baseSalary(request.baseSalary())
                .allowance(BigDecimal.ZERO).status(ContractSalaryVersionStatus.PENDING_APPROVAL)
                .effectiveDate(request.effectiveDate()).decisionReference(request.decisionReference().trim())
                .proposedBy(proposer.getId()).build());
    }

    @Transactional
    public ContractSalaryVersion approveSalary(Long id, User approver) {
        ContractSalaryVersion version = salaryVersions.findForApproval(id)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        if (version.getStatus() != ContractSalaryVersionStatus.PENDING_APPROVAL) {
            throw invalid("Chỉ phê duyệt quyết định lương đang chờ");
        }
        if (approver.getId().equals(version.getProposedBy())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Người đề xuất không được tự phê duyệt lương");
        }
        List<BigDecimal> regionalMinimums = jdbc.query("""
                SELECT w.minimum_monthly_wage
                FROM employment_assignment_versions a
                JOIN branch_wage_rules w ON w.branch_id = a.branch_id
                WHERE a.user_id = ? AND a.effective_from <= ?
                  AND (a.effective_to IS NULL OR a.effective_to >= ?)
                  AND w.effective_from <= ? AND (w.effective_to IS NULL OR w.effective_to >= ?)
                """, (rs, row) -> rs.getBigDecimal(1), version.getUserId(), version.getEffectiveDate(),
                version.getEffectiveDate(), version.getEffectiveDate(), version.getEffectiveDate());
        if (regionalMinimums.size() != 1) {
            throw invalid("Chưa xác định được lương tối thiểu vùng và nơi làm việc tại ngày hiệu lực");
        }
        if (version.getBaseSalary().compareTo(regionalMinimums.get(0)) < 0) {
            throw invalid("Lương theo công việc/chức danh thấp hơn mức tối thiểu vùng tại nơi làm việc");
        }
        version.setStatus(ContractSalaryVersionStatus.ACTIVE);
        version.setApprovedBy(approver.getId());
        version.setApprovedAt(LocalDateTime.now());
        return salaryVersions.save(version);
    }

    public List<ContractSalaryVersion> salaryHistory(Long userId) {
        users.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        return salaryVersions.findByUserIdOrderByVersionNumberDesc(userId);
    }

    public ContractSalaryVersion salaryDecision(Long id) {
        return salaryVersions.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
    }

    @Transactional
    public void recordAssignment(User user, User operator, LocalDate effectiveDate) {
        if (user.getJobTitleEntity() == null || user.getJobTitleEntity().getId() == null
                || user.getBranch() == null || user.getBranch().getId() == null
                || user.getDepartmentEntity() == null || user.getDepartmentEntity().getDomain() == null) {
            throw invalid("Nhân viên cần chức danh, chi nhánh và miền nhiệm vụ để xác lập chế độ");
        }
        Long locked = jdbc.queryForObject("""
                SELECT COUNT(*) FROM timesheet_periods
                WHERE `year` = ? AND `month` = ? AND status = 'LOCKED'
                """, Long.class, effectiveDate.getYear(), effectiveDate.getMonthValue());
        if (locked != null && locked > 0) {
            throw invalid("Kỳ công đã khóa; không thể sửa lịch sử chức danh hoặc chi nhánh của kỳ");
        }
        lockPolicyPublication();
        List<Long> sameDay = jdbc.queryForList("""
                SELECT id FROM employment_assignment_versions
                WHERE user_id = ? AND effective_from = ?
                """, Long.class, user.getId(), effectiveDate);
        if (!sameDay.isEmpty()) {
            Long referenced = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM payroll_line_segments WHERE assignment_version_id = ?
                    """, Long.class, sameDay.get(0));
            if (referenced != null && referenced > 0) {
                throw invalid("Phân công đã được dùng tính lương, cần quyết định điều chỉnh mới");
            }
            jdbc.update("""
                    UPDATE employment_assignment_versions
                    SET job_title_id = ?, branch_id = ?, domain = ?, decision_reference = ?, recorded_by = ?
                    WHERE id = ?
                    """, user.getJobTitleEntity().getId(), user.getBranch().getId(),
                    user.getDepartmentEntity().getDomain(), "USER_PROFILE_UPDATE", operator.getId(), sameDay.get(0));
            return;
        }
        closePrevious("employment_assignment_versions", "user_id = ?", user.getId(), effectiveDate);
        jdbc.update("""
                INSERT INTO employment_assignment_versions
                  (user_id, job_title_id, branch_id, domain, effective_from, decision_reference, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, user.getId(), user.getJobTitleEntity().getId(), user.getBranch().getId(),
                user.getDepartmentEntity().getDomain(), effectiveDate, "USER_PROFILE_UPDATE", operator.getId());
    }

    @Transactional
    public void publishAllowance(AllowancePolicy p, User approver) {
        if (p == null || p.jobTitleId() == null || !jobTitles.existsById(p.jobTitleId())
                || p.monthlyAmount() == null || p.monthlyAmount().signum() < 0
                || p.effectiveFrom() == null || blank(p.decisionReference())) {
            throw invalid("Chức danh, mức phụ cấp, ngày hiệu lực và số quyết định là bắt buộc");
        }
        String domain = p.domain() == null || p.domain().isBlank() ? "ALL" : p.domain().trim().toUpperCase();
        if (!Set.of("ALL", "GENERAL", "HR", "PAYROLL", "BUSINESS", "TECH").contains(domain)) {
            throw invalid("Miền áp dụng phụ cấp không hợp lệ");
        }
        lockPolicyPublication();
        List<Long> later = jdbc.queryForList("""
                SELECT id FROM job_title_allowance_rules
                WHERE job_title_id = ? AND domain = ? AND effective_from >= ?
                """, Long.class, p.jobTitleId(), domain, p.effectiveFrom());
        if (!later.isEmpty()) throw invalid("Ngày hiệu lực trùng hoặc sớm hơn một quy định đã ban hành");
        jdbc.update("""
                UPDATE job_title_allowance_rules SET effective_to = ?
                WHERE job_title_id = ? AND domain = ? AND effective_from < ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                """, p.effectiveFrom().minusDays(1), p.jobTitleId(), domain,
                p.effectiveFrom(), p.effectiveFrom());
        jdbc.update("""
                INSERT INTO job_title_allowance_rules
                  (job_title_id, domain, monthly_amount, included_in_insurance_basis, effective_from,
                   decision_reference, legal_reference, approved_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, p.jobTitleId(), domain, p.monthlyAmount(), true,
                p.effectiveFrom(), p.decisionReference().trim(),
                "NĐ 158/2025/NĐ-CP Điều 7: phụ cấp chức danh cố định theo hợp đồng", approver.getId());
    }

    @Transactional
    public void publishEnrollment(InsuranceEnrollment p, User approver) {
        if (p == null || p.userId() == null || !users.existsById(p.userId())
                || p.effectiveFrom() == null || p.contractKind() == null || p.citizenship() == null
                || p.contractStartDate() == null || blank(p.contractReference())
                || p.effectiveFrom().isBefore(p.contractStartDate())
                || (p.contractEndDate() != null && p.effectiveFrom().isAfter(p.contractEndDate()))
                || (p.contractEndDate() != null && p.contractEndDate().isBefore(p.contractStartDate()))) {
            throw invalid("Cần loại hợp đồng, quốc tịch, ngày hợp đồng và số tham chiếu hợp lệ");
        }
        if (p.citizenship() == Citizenship.FOREIGN || p.pensionRecipient()) {
            throw invalid("Trường hợp lao động nước ngoài hoặc đang hưởng lương hưu cần thẩm định chế độ riêng trước khi ghi nhận");
        }
        if (p.contractKind() == ContractKind.LABOR_CONTRACT && p.contractEndDate() != null
                && p.contractEndDate().isBefore(p.contractStartDate().plusMonths(1).minusDays(1))) {
            throw invalid("Hợp đồng lao động dưới một tháng cần thẩm định trước khi ghi nhận bảo hiểm");
        }
        boolean enrolled = p.contractKind() == ContractKind.LABOR_CONTRACT;
        String legalReference = enrolled
                ? "Luật BHXH 41/2024/QH15; Luật BHYT 51/2024/QH15; Luật Việc làm 74/2025/QH15"
                : "Hợp đồng thử việc riêng: không thuộc tham gia BH bắt buộc qua hợp đồng lao động";
        lockPolicyPublication();
        closePrevious("employee_insurance_enrollments", "user_id = ?", p.userId(), p.effectiveFrom());
        jdbc.update("""
                INSERT INTO employee_insurance_enrollments
                  (user_id, effective_from, effective_to, contract_kind, citizenship, pension_recipient,
                   contract_start_date, contract_end_date, social_insurance, health_insurance,
                   unemployment_insurance, contract_reference, legal_reference, approved_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, p.userId(), p.effectiveFrom(), p.contractEndDate(), p.contractKind().name(), p.citizenship().name(),
                p.pensionRecipient(), p.contractStartDate(), p.contractEndDate(), enrolled, enrolled,
                enrolled, p.contractReference().trim(), legalReference, approver.getId());
    }

    public List<AllowanceRuleView> allowanceHistory(Long jobTitleId) {
        return jdbc.query("SELECT * FROM job_title_allowance_rules WHERE job_title_id = ? ORDER BY effective_from DESC",
                (rs, row) -> new AllowanceRuleView(rs.getLong("id"), rs.getLong("job_title_id"), rs.getString("domain"),
                        rs.getBigDecimal("monthly_amount"), rs.getBoolean("included_in_insurance_basis"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                        rs.getString("decision_reference"), rs.getString("legal_reference"),
                        rs.getObject("approved_by", Long.class)), jobTitleId);
    }

    /** Company policy is readable by its authorized viewers; personal salary remains scoped separately. */
    public List<AllowanceRuleView> ownAllowanceHistory(Long userId) {
        return jdbc.query("""
                SELECT DISTINCT a.* FROM job_title_allowance_rules a
                JOIN employment_assignment_versions e ON e.job_title_id = a.job_title_id
                  AND (a.domain = e.domain OR a.domain = 'ALL')
                WHERE e.user_id = ? ORDER BY a.effective_from DESC
                """, (rs, row) -> new AllowanceRuleView(rs.getLong("id"), rs.getLong("job_title_id"),
                        rs.getString("domain"), rs.getBigDecimal("monthly_amount"),
                        rs.getBoolean("included_in_insurance_basis"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                        rs.getString("decision_reference"), rs.getString("legal_reference"),
                        rs.getObject("approved_by", Long.class)), userId);
    }

    public List<InsuranceRuleView> insuranceHistory() {
        return jdbc.query("SELECT * FROM statutory_insurance_rules ORDER BY effective_from DESC",
                (rs, row) -> new InsuranceRuleView(rs.getLong("id"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                        rs.getBigDecimal("employee_social_rate"), rs.getBigDecimal("employee_health_rate"),
                        rs.getBigDecimal("employee_unemployment_rate"), rs.getBigDecimal("employer_social_rate"),
                        rs.getBigDecimal("employer_health_rate"), rs.getBigDecimal("employer_unemployment_rate"),
                        rs.getBigDecimal("social_health_maximum_basis"), rs.getString("legal_reference"),
                        rs.getObject("approved_by", Long.class)));
    }

    public List<BranchWageRuleView> branchWageHistory(Long branchId) {
        return jdbc.query("SELECT * FROM branch_wage_rules WHERE branch_id = ? ORDER BY effective_from DESC",
                (rs, row) -> new BranchWageRuleView(rs.getLong("id"), rs.getLong("branch_id"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                        rs.getBigDecimal("minimum_monthly_wage"),
                        rs.getBigDecimal("unemployment_maximum_basis"), rs.getString("legal_reference"),
                        rs.getObject("approved_by", Long.class)), branchId);
    }

    public List<InsuranceEnrollmentView> enrollmentHistory(Long userId) {
        return jdbc.query("SELECT * FROM employee_insurance_enrollments WHERE user_id = ? ORDER BY effective_from DESC",
                (rs, row) -> new InsuranceEnrollmentView(rs.getLong("id"), rs.getLong("user_id"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                        ContractKind.valueOf(rs.getString("contract_kind")),
                        Citizenship.valueOf(rs.getString("citizenship")), rs.getBoolean("pension_recipient"),
                        rs.getDate("contract_start_date").toLocalDate(),
                        rs.getDate("contract_end_date") == null ? null : rs.getDate("contract_end_date").toLocalDate(),
                        rs.getBoolean("social_insurance"), rs.getBoolean("health_insurance"),
                        rs.getBoolean("unemployment_insurance"), rs.getString("contract_reference"),
                        rs.getString("legal_reference"), rs.getObject("approved_by", Long.class)), userId);
    }

    private void closePrevious(String table, String scope, Long scopeId, LocalDate starts) {
        // table and scope are fixed internal literals, never client input.
        List<Long> later = jdbc.queryForList("SELECT id FROM " + table + " WHERE " + scope
                + " AND effective_from >= ?", Long.class, scopeId, starts);
        if (!later.isEmpty()) {
            throw invalid("Ngày hiệu lực trùng hoặc sớm hơn một quy định đã ban hành");
        }
        jdbc.update("UPDATE " + table + " SET effective_to = ? WHERE " + scope
                + " AND effective_from < ? AND (effective_to IS NULL OR effective_to >= ?)",
                starts.minusDays(1), scopeId, starts, starts);
    }

    private void lockPolicyPublication() {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private AppException invalid(String message) {
        return new AppException(ErrorCode.VALIDATION_FAILED, message);
    }
}
