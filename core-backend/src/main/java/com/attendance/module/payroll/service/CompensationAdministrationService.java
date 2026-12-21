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
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CompensationAdministrationService {
    private static final Set<String> VALID_DOMAINS = Set.of("ALL", "GENERAL", "HR", "PAYROLL", "BUSINESS", "TECH");

    private final JdbcTemplate jdbc;
    private final ContractSalaryVersionRepository salaryVersions;
    private final UserRepository users;
    private final JobTitleRepository jobTitles;
    private final CompensationPolicyService compensationPolicies;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.system.repository.PolicyRepository policyRepository;

    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.service.PolicyEmbeddingService policyEmbeddingService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.auth.repository.PermissionRepository permissionRepository;

    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.chatbot.service.ChatbotHandoffService chatbotHandoffService;

    public record SalaryProposal(BigDecimal baseSalary, LocalDate effectiveDate, String decisionReference) {}
    public record RoleOptionView(
            Long roleId,
            String roleCode,
            String roleName,
            Integer roleLevel,
            String displayName,
            long assignedUsersCount) {}
    public record RoleCompensationPolicyRequest(
            Long roleId,
            String roleCode,
            Integer roleLevel,
            String domain,
            BigDecimal minBaseSalary,
            BigDecimal referenceBaseSalary,
            BigDecimal maxBaseSalary,
            BigDecimal monthlyAllowance,
            LocalDate effectiveFrom,
            String decisionReference,
            Long sourcePolicyId,
            String notes,
            Boolean autoPublishPolicyDocument,
            String policyVisibility) {}
    public record RoleCompensationPolicyView(
            Long id,
            Long roleId,
            String roleCode,
            String roleName,
            Integer roleLevel,
            String domain,
            BigDecimal minBaseSalary,
            BigDecimal referenceBaseSalary,
            BigDecimal maxBaseSalary,
            BigDecimal monthlyAllowance,
            boolean includedInInsuranceBasis,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            String decisionReference,
            String legalReference,
            Long approvedBy,
            Long sourcePolicyId,
            String sourcePolicyTitle,
            String notes) {}
    public record ResolvedRoleCompensationView(
            Long roleId,
            String roleCode,
            String roleName,
            Integer roleLevel,
            String domain,
            BigDecimal minBaseSalary,
            BigDecimal referenceBaseSalary,
            BigDecimal maxBaseSalary,
            BigDecimal monthlyAllowance,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            String decisionReference,
            Long sourcePolicyId,
            String sourcePolicyTitle,
            BigDecimal branchMinimumWage,
            LocalDate branchWageEffectiveFrom) {}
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
    public ContractSalaryVersion recordInitialSalary(
            User user,
            BigDecimal baseSalary,
            LocalDate effectiveDate,
            String decisionReference,
            User operator) {
        if (user == null || user.getId() == null || baseSalary == null || baseSalary.signum() <= 0 || effectiveDate == null) {
            throw invalid("Lương hợp đồng ban đầu phải lớn hơn 0 và có ngày hiệu lực hợp lệ");
        }
        List<BigDecimal> regionalMinimums = jdbc.query("""
                SELECT w.minimum_monthly_wage
                FROM employment_assignment_versions a
                JOIN branch_wage_rules w ON w.branch_id = a.branch_id
                WHERE a.user_id = ? AND a.effective_from <= ?
                  AND (a.effective_to IS NULL OR a.effective_to >= ?)
                  AND w.effective_from <= ? AND (w.effective_to IS NULL OR w.effective_to >= ?)
                """, (rs, row) -> rs.getBigDecimal(1),
                user.getId(), effectiveDate, effectiveDate, effectiveDate, effectiveDate);
        if (regionalMinimums.size() == 1 && baseSalary.compareTo(regionalMinimums.get(0)) < 0) {
            throw invalid("Lương hợp đồng ban đầu thấp hơn mức tối thiểu vùng tại chi nhánh làm việc");
        }
        String ref = !blank(decisionReference)
                ? decisionReference.trim()
                : "HDLD-" + (user.getEmployeeCode() != null && !user.getEmployeeCode().isBlank()
                        ? user.getEmployeeCode()
                        : user.getId());
        Long operatorId = operator != null ? operator.getId() : null;
        return salaryVersions.save(ContractSalaryVersion.builder()
                .userId(user.getId())
                .versionNumber(1)
                .baseSalary(baseSalary)
                .allowance(BigDecimal.ZERO)
                .status(ContractSalaryVersionStatus.ACTIVE)
                .effectiveDate(effectiveDate)
                .decisionReference(ref)
                .proposedBy(operatorId)
                .approvedBy(operatorId)
                .approvedAt(LocalDateTime.now())
                .build());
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
        ContractSalaryVersion saved = salaryVersions.save(version);
        if (chatbotHandoffService != null && saved.getUserId() != null) {
            try {
                chatbotHandoffService.autoResolveMatchingHandoffs(saved.getUserId(), Set.of("salary"), approver);
            } catch (Exception ignored) {
                // Không ảnh hưởng giao dịch phê duyệt lương chính
            }
        }
        return saved;
    }

    public List<ContractSalaryVersion> salaryHistory(Long userId) {
        users.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        return salaryVersions.findByUserIdOrderByVersionNumberDesc(userId);
    }

    public ContractSalaryVersion salaryDecision(Long id) {
        return salaryVersions.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
    }

    public boolean hasAssignment(Long userId) {
        if (userId == null) {
            return false;
        }
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM employment_assignment_versions WHERE user_id = ?",
                Long.class, userId);
        return count != null && count > 0;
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
        RoleAndLevel roleAndLevel = resolveUserRoleAndLevel(user);
        Long operatorId = operator != null ? operator.getId() : null;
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
                    SET job_title_id = ?, role_id = ?, role_level = ?, branch_id = ?, domain = ?, decision_reference = ?, recorded_by = ?
                    WHERE id = ?
                    """, user.getJobTitleEntity().getId(), roleAndLevel.roleId(), roleAndLevel.roleLevel(),
                    user.getBranch().getId(), user.getDepartmentEntity().getDomain(), "USER_PROFILE_UPDATE", operatorId, sameDay.get(0));
            return;
        }
        closePrevious("employment_assignment_versions", "user_id = ?", user.getId(), effectiveDate);
        jdbc.update("""
                INSERT INTO employment_assignment_versions
                  (user_id, job_title_id, role_id, role_level, branch_id, domain, effective_from, decision_reference, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, user.getId(), user.getJobTitleEntity().getId(), roleAndLevel.roleId(), roleAndLevel.roleLevel(),
                user.getBranch().getId(), user.getDepartmentEntity().getDomain(), effectiveDate, "USER_PROFILE_UPDATE", operatorId);
    }

    public List<RoleOptionView> listRoleOptions() {
        List<SystemRoleRow> roles = jdbc.query("""
                SELECT id, role_code, role_name
                FROM system_roles
                WHERE role_code <> 'ROLE_SUPER_ADMIN'
                ORDER BY id ASC
                """, (rs, rowNum) -> new SystemRoleRow(rs.getLong("id"), rs.getString("role_code"), rs.getString("role_name")));
        List<RoleLevelCountRow> assignedLevels = jdbc.query("""
                SELECT role_id, level, COUNT(*) AS cnt
                FROM user_roles
                GROUP BY role_id, level
                ORDER BY role_id ASC, level ASC
                """, (rs, rowNum) -> new RoleLevelCountRow(rs.getLong("role_id"), rs.getInt("level"), rs.getLong("cnt")));
        List<RoleLevelPair> policyLevels = jdbc.query("""
                SELECT DISTINCT role_id, role_level
                FROM role_compensation_policies
                ORDER BY role_id ASC, role_level ASC
                """, (rs, rowNum) -> new RoleLevelPair(rs.getLong("role_id"), rs.getInt("role_level")));

        List<RoleOptionView> result = new java.util.ArrayList<>();
        for (SystemRoleRow sr : roles) {
            java.util.LinkedHashMap<Integer, Long> levelCounts = new java.util.LinkedHashMap<>();
            for (RoleLevelCountRow al : assignedLevels) {
                if (sr.id().equals(al.roleId())) {
                    levelCounts.put(al.level(), al.count());
                }
            }
            for (RoleLevelPair pl : policyLevels) {
                if (sr.id().equals(pl.roleId())) {
                    levelCounts.putIfAbsent(pl.roleLevel(), 0L);
                }
            }
            if (levelCounts.isEmpty()) {
                int defaultLevel = switch (sr.roleCode() != null ? sr.roleCode().toUpperCase(Locale.ROOT) : "") {
                    case "ROLE_MANAGER", "ROLE_LINE_MANAGER" -> 1;
                    case "ROLE_DIRECTOR", "ROLE_EXECUTIVE" -> 1;
                    default -> 0;
                };
                levelCounts.put(defaultLevel, 0L);
                if ("ROLE_DIRECTOR".equalsIgnoreCase(sr.roleCode())) {
                    levelCounts.putIfAbsent(2, 0L);
                }
            }
            boolean multiLevel = levelCounts.size() > 1;
            for (var entry : levelCounts.entrySet()) {
                int level = entry.getKey();
                long cnt = entry.getValue();
                String display = sr.roleName() + (multiLevel || level > 0 ? " (Bậc " + level + ")" : "");
                result.add(new RoleOptionView(sr.id(), sr.roleCode(), sr.roleName(), level, display, cnt));
            }
        }
        return result;
    }

    @Transactional
    public RoleCompensationPolicyView publishRoleCompensationPolicy(RoleCompensationPolicyRequest req, User actor) {
        ValidatedRolePolicy validated = validateRolePolicyRequest(req, true);
        lockPolicyPublication();
        List<Long> later = jdbc.queryForList("""
                SELECT id FROM role_compensation_policies
                WHERE role_id = ? AND role_level = ? AND domain = ? AND effective_from >= ?
                """, Long.class, validated.roleId(), validated.roleLevel(), validated.domain(), validated.effectiveFrom());
        if (!later.isEmpty()) {
            throw invalid("Ngày hiệu lực trùng hoặc sớm hơn một quy định đã ban hành cho vai trò và miền này");
        }
        Long sourcePolicyId = validated.sourcePolicyId();
        if (sourcePolicyId != null && policyRepository != null && !policyRepository.existsById(sourcePolicyId)) {
            throw invalid("Quy chế căn cứ không tồn tại");
        }
        if (sourcePolicyId == null && !Boolean.FALSE.equals(req.autoPublishPolicyDocument()) && policyRepository != null) {
            com.attendance.module.system.model.Policy doc = createLinkedPolicyDocument(validated, req.policyVisibility(), actor);
            sourcePolicyId = doc.getId();
        }
        jdbc.update("""
                UPDATE role_compensation_policies SET effective_to = ?
                WHERE role_id = ? AND role_level = ? AND domain = ? AND effective_from < ?
                  AND (effective_to IS NULL OR effective_to >= ?)
                """, validated.effectiveFrom().minusDays(1), validated.roleId(), validated.roleLevel(),
                validated.domain(), validated.effectiveFrom(), validated.effectiveFrom());
        jdbc.update("""
                INSERT INTO role_compensation_policies
                  (role_id, role_level, domain, min_base_salary, reference_base_salary, max_base_salary,
                   monthly_amount, included_in_insurance_basis, effective_from, decision_reference, legal_reference,
                   approved_by, source_policy_id, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                validated.roleId(), validated.roleLevel(), validated.domain(),
                validated.minBaseSalary(), validated.referenceBaseSalary(), validated.maxBaseSalary(),
                validated.monthlyAllowance(), true, validated.effectiveFrom(),
                validated.decisionReference(),
                "NĐ 158/2025/NĐ-CP Điều 7: phụ cấp cố định theo quy chế và hợp đồng",
                actor != null ? actor.getId() : null,
                sourcePolicyId,
                validated.notes());
        List<RoleCompensationPolicyView> created = jdbc.query(ROLE_POLICY_SELECT + """
                WHERE a.role_id = ? AND a.role_level = ? AND a.domain = ? AND a.effective_from = ?
                ORDER BY a.id DESC LIMIT 1
                """, ROLE_POLICY_MAPPER, validated.roleId(), validated.roleLevel(), validated.domain(), validated.effectiveFrom());
        return created.get(0);
    }

    @Transactional
    public void syncRolePoliciesFromPolicy(com.attendance.module.system.model.Policy savedPolicy,
            List<RoleCompensationPolicyRequest> items, User actor) {
        if (savedPolicy == null || savedPolicy.getId() == null || items == null || items.isEmpty()) {
            return;
        }
        LocalDate defaultEffectiveFrom = savedPolicy.getEffectiveFrom() != null
                ? savedPolicy.getEffectiveFrom() : LocalDate.now();
        lockPolicyPublication();
        for (RoleCompensationPolicyRequest raw : items) {
            if (raw == null) continue;
            RoleCompensationPolicyRequest normalizedReq = new RoleCompensationPolicyRequest(
                    raw.roleId(),
                    raw.roleCode(),
                    raw.roleLevel(),
                    raw.domain(),
                    raw.minBaseSalary(),
                    raw.referenceBaseSalary(),
                    raw.maxBaseSalary(),
                    raw.monthlyAllowance(),
                    raw.effectiveFrom() != null ? raw.effectiveFrom() : defaultEffectiveFrom,
                    !blank(raw.decisionReference()) ? raw.decisionReference() : "QC-" + savedPolicy.getId(),
                    savedPolicy.getId(),
                    raw.notes(),
                    false,
                    null);
            ValidatedRolePolicy v = validateRolePolicyRequest(normalizedReq, false);

            List<ExistingRuleRow> sameStart = jdbc.query("""
                    SELECT id, source_policy_id, min_base_salary, reference_base_salary, max_base_salary,
                           monthly_amount, decision_reference, notes
                    FROM role_compensation_policies
                    WHERE role_id = ? AND role_level = ? AND domain = ? AND effective_from = ?
                    """, (rs, rowNum) -> new ExistingRuleRow(
                            rs.getLong("id"),
                            rs.getObject("source_policy_id", Long.class),
                            rs.getBigDecimal("min_base_salary"),
                            rs.getBigDecimal("reference_base_salary"),
                            rs.getBigDecimal("max_base_salary"),
                            rs.getBigDecimal("monthly_amount"),
                            rs.getString("decision_reference"),
                            rs.getString("notes")),
                    v.roleId(), v.roleLevel(), v.domain(), v.effectiveFrom());

            if (!sameStart.isEmpty()) {
                ExistingRuleRow existing = sameStart.get(0);
                if (!savedPolicy.getId().equals(existing.sourcePolicyId())) {
                    throw invalid("Đã có chính sách lương cho vai trò " + v.roleDisplayName()
                            + " tại ngày hiệu lực " + v.effectiveFrom() + "; vui lòng chọn ngày hiệu lực mới");
                }
                boolean valuesUnchanged = amountsEqual(existing.minBaseSalary(), v.minBaseSalary())
                        && amountsEqual(existing.referenceBaseSalary(), v.referenceBaseSalary())
                        && amountsEqual(existing.maxBaseSalary(), v.maxBaseSalary())
                        && amountsEqual(existing.monthlyAllowance(), v.monthlyAllowance());
                if (valuesUnchanged) {
                    jdbc.update("""
                            UPDATE role_compensation_policies
                            SET decision_reference = ?, notes = ?
                            WHERE id = ?
                            """, v.decisionReference(), v.notes(), existing.id());
                    continue;
                }
                ensureRuleMutable(existing.id(), v.effectiveFrom());
                jdbc.update("""
                        UPDATE role_compensation_policies
                        SET min_base_salary = ?, reference_base_salary = ?, max_base_salary = ?,
                            monthly_amount = ?, decision_reference = ?, notes = ?, approved_by = ?
                        WHERE id = ?
                        """, v.minBaseSalary(), v.referenceBaseSalary(), v.maxBaseSalary(),
                        v.monthlyAllowance(), v.decisionReference(), v.notes(),
                        actor != null ? actor.getId() : null, existing.id());
                continue;
            }

            List<Long> later = jdbc.queryForList("""
                    SELECT id FROM role_compensation_policies
                    WHERE role_id = ? AND role_level = ? AND domain = ? AND effective_from > ?
                    """, Long.class, v.roleId(), v.roleLevel(), v.domain(), v.effectiveFrom());
            if (!later.isEmpty()) {
                throw invalid("Ngày hiệu lực của quy chế sớm hơn chính sách đã ban hành cho "
                        + v.roleDisplayName() + " (" + v.domain() + ")");
            }
            jdbc.update("""
                    UPDATE role_compensation_policies SET effective_to = ?
                    WHERE role_id = ? AND role_level = ? AND domain = ? AND effective_from < ?
                      AND (effective_to IS NULL OR effective_to >= ?)
                    """, v.effectiveFrom().minusDays(1), v.roleId(), v.roleLevel(), v.domain(),
                    v.effectiveFrom(), v.effectiveFrom());
            jdbc.update("""
                    INSERT INTO role_compensation_policies
                      (role_id, role_level, domain, min_base_salary, reference_base_salary, max_base_salary,
                       monthly_amount, included_in_insurance_basis, effective_from, decision_reference, legal_reference,
                       approved_by, source_policy_id, notes)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, v.roleId(), v.roleLevel(), v.domain(),
                    v.minBaseSalary(), v.referenceBaseSalary(), v.maxBaseSalary(),
                    v.monthlyAllowance(), true, v.effectiveFrom(), v.decisionReference(),
                    "NĐ 158/2025/NĐ-CP Điều 7: phụ cấp cố định theo quy chế và hợp đồng",
                    actor != null ? actor.getId() : null, savedPolicy.getId(), v.notes());
        }
    }

    public List<RoleCompensationPolicyView> roleCompensationPolicyHistory(Long roleId, Integer roleLevel) {
        if (roleId == null) {
            return jdbc.query(ROLE_POLICY_SELECT + " ORDER BY a.effective_from DESC, a.role_id ASC, a.role_level DESC, a.id DESC",
                    ROLE_POLICY_MAPPER);
        }
        if (roleLevel != null) {
            return jdbc.query(ROLE_POLICY_SELECT + """
                    WHERE a.role_id = ? AND a.role_level = ?
                    ORDER BY a.effective_from DESC, a.domain ASC, a.id DESC
                    """, ROLE_POLICY_MAPPER, roleId, roleLevel);
        }
        return jdbc.query(ROLE_POLICY_SELECT + """
                WHERE a.role_id = ?
                ORDER BY a.effective_from DESC, a.role_level DESC, a.domain ASC, a.id DESC
                """, ROLE_POLICY_MAPPER, roleId);
    }

    public List<RoleCompensationPolicyView> roleCompensationPoliciesBySourcePolicy(Long policyId) {
        if (policyId == null) return List.of();
        return jdbc.query(ROLE_POLICY_SELECT + """
                WHERE a.source_policy_id = ?
                ORDER BY a.effective_from DESC, a.role_id ASC, a.role_level DESC, a.domain ASC, a.id DESC
                """, ROLE_POLICY_MAPPER, policyId);
    }

    public ResolvedRoleCompensationView resolveRoleCompensation(
            Long roleId, Integer roleLevel, Long userId, String employmentStatus, String domain, LocalDate asOf, Long branchId) {
        LocalDate effectiveAsOf = asOf != null ? asOf : LocalDate.now();
        Long targetRoleId = roleId;
        Integer targetLevel = roleLevel;
        String targetDomain = blank(domain) ? null : normalizeDomain(domain);
        Long targetBranchId = branchId;

        if (userId != null) {
            User employee = users.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
            if (targetRoleId == null) {
                RoleAndLevel resolved = resolveUserRoleAndLevel(employee);
                targetRoleId = resolved.roleId();
                if (targetLevel == null) targetLevel = resolved.roleLevel();
            }
            if (targetDomain == null && employee.getDepartmentEntity() != null) {
                targetDomain = normalizeDomain(employee.getDepartmentEntity().getDomain());
            }
            if (targetBranchId == null && employee.getBranch() != null) {
                targetBranchId = employee.getBranch().getId();
            }
        }
        if (targetRoleId == null) {
            targetRoleId = resolveDefaultEntryRoleId(employmentStatus);
        }
        if (targetLevel == null) {
            targetLevel = 0;
        }
        if (targetDomain == null) targetDomain = "ALL";

        SystemRoleRow roleInfo = targetRoleId != null ? findSystemRoleById(targetRoleId) : null;
        String roleCode = roleInfo != null ? roleInfo.roleCode() : null;
        String roleName = roleInfo != null ? roleInfo.roleName() : null;

        List<RoleCompensationPolicyView> matched = List.of();
        RoleCompensationPolicyView allDomainPolicy = null;
        if (targetRoleId != null) {
            if (!"ALL".equals(targetDomain)) {
                matched = jdbc.query(ROLE_POLICY_SELECT + """
                        WHERE a.role_id = ? AND a.role_level = ? AND a.domain = ?
                          AND a.effective_from <= ? AND (a.effective_to IS NULL OR a.effective_to >= ?)
                        ORDER BY a.effective_from DESC, a.id DESC LIMIT 1
                        """, ROLE_POLICY_MAPPER, targetRoleId, targetLevel, targetDomain, effectiveAsOf, effectiveAsOf);
            }
            List<RoleCompensationPolicyView> allMatched = jdbc.query(ROLE_POLICY_SELECT + """
                    WHERE a.role_id = ? AND a.role_level = ? AND a.domain = 'ALL'
                      AND a.effective_from <= ? AND (a.effective_to IS NULL OR a.effective_to >= ?)
                    ORDER BY a.effective_from DESC, a.id DESC LIMIT 1
                    """, ROLE_POLICY_MAPPER, targetRoleId, targetLevel, effectiveAsOf, effectiveAsOf);
            if (!allMatched.isEmpty()) {
                allDomainPolicy = allMatched.get(0);
                if (matched.isEmpty()) {
                    matched = allMatched;
                }
            }
        }

        BigDecimal minWage = null;
        LocalDate minWageEffectiveFrom = null;
        if (targetBranchId != null) {
            List<BranchWageRow> wages = jdbc.query("""
                    SELECT minimum_monthly_wage, effective_from FROM branch_wage_rules
                    WHERE branch_id = ? AND effective_from <= ?
                      AND (effective_to IS NULL OR effective_to >= ?)
                    ORDER BY effective_from DESC LIMIT 1
                    """, (rs, rowNum) -> new BranchWageRow(rs.getBigDecimal(1), rs.getDate(2).toLocalDate()),
                    targetBranchId, effectiveAsOf, effectiveAsOf);
            if (!wages.isEmpty()) {
                minWage = wages.get(0).minimumWage();
                minWageEffectiveFrom = wages.get(0).effectiveFrom();
            }
        }

        if (matched.isEmpty()) {
            return new ResolvedRoleCompensationView(
                    targetRoleId, roleCode, roleName, targetLevel, targetDomain,
                    null, null, null, null,
                    null, null, null, null, null,
                    minWage, minWageEffectiveFrom);
        }
        RoleCompensationPolicyView policy = matched.get(0);
        boolean useAllSalaryBenchmarks = allDomainPolicy != null
                && policy.minBaseSalary() == null
                && policy.referenceBaseSalary() == null
                && policy.maxBaseSalary() == null;
        BigDecimal minBaseSalary = useAllSalaryBenchmarks ? allDomainPolicy.minBaseSalary() : policy.minBaseSalary();
        BigDecimal referenceBaseSalary = useAllSalaryBenchmarks ? allDomainPolicy.referenceBaseSalary() : policy.referenceBaseSalary();
        BigDecimal maxBaseSalary = useAllSalaryBenchmarks ? allDomainPolicy.maxBaseSalary() : policy.maxBaseSalary();
        Long sourcePolicyId = policy.sourcePolicyId() != null
                ? policy.sourcePolicyId()
                : (useAllSalaryBenchmarks ? allDomainPolicy.sourcePolicyId() : null);
        String sourcePolicyTitle = policy.sourcePolicyTitle() != null
                ? policy.sourcePolicyTitle()
                : (useAllSalaryBenchmarks ? allDomainPolicy.sourcePolicyTitle() : null);
        return new ResolvedRoleCompensationView(
                policy.roleId(), policy.roleCode(), policy.roleName(), policy.roleLevel(), policy.domain(),
                minBaseSalary, referenceBaseSalary, maxBaseSalary,
                policy.monthlyAllowance(), policy.effectiveFrom(), policy.effectiveTo(),
                policy.decisionReference(), sourcePolicyId, sourcePolicyTitle,
                minWage, minWageEffectiveFrom);
    }

    @Transactional
    public void ensureDefaultInsuranceEnrollment(
            User user,
            com.attendance.enums.EmploymentStatus employmentStatus,
            LocalDate effectiveFrom,
            String contractReference,
            User operator) {
        if (user == null || user.getId() == null || employmentStatus == null || effectiveFrom == null) {
            return;
        }
        ContractKind contractKind = switch (employmentStatus) {
            case ACTIVE -> ContractKind.LABOR_CONTRACT;
            case PROBATION -> ContractKind.SEPARATE_PROBATION;
            default -> null;
        };
        if (contractKind == null) {
            return;
        }
        boolean enrolled = contractKind == ContractKind.LABOR_CONTRACT;
        String prefix = enrolled ? "HDLD-" : "HDTV-";
        String ref = !blank(contractReference)
                ? contractReference.trim()
                : prefix + (!blank(user.getEmployeeCode()) ? user.getEmployeeCode().trim() : user.getId());
        String legalReference = enrolled
                ? "Luật BHXH 41/2024/QH15; Luật BHYT 51/2024/QH15; Luật Việc làm 74/2025/QH15"
                : "Hợp đồng thử việc riêng: không thuộc tham gia BH bắt buộc qua hợp đồng lao động";
        Long approverId = (operator != null && operator.getId() != null) ? operator.getId() : user.getId();

        lockPolicyPublication();

        // Keep same-day calls idempotent or update in place when unreferenced
        // (e.g. PROBATION -> ACTIVE transition on the onboarding date).
        List<EnrollmentRow> sameDay = jdbc.query("""
                SELECT id, contract_kind FROM employee_insurance_enrollments
                WHERE user_id = ? AND effective_from = ?
                """, (rs, rowNum) -> new EnrollmentRow(rs.getLong(1), rs.getString(2)),
                user.getId(), effectiveFrom);
        if (!sameDay.isEmpty()) {
            EnrollmentRow current = sameDay.get(0);
            if (contractKind.name().equals(current.contractKind())) {
                return;
            }
            Long payrollRefs = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM payroll_lines WHERE insurance_enrollment_id = ?",
                    Long.class, current.id());
            Long declRefs = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM insurance_monthly_declarations WHERE insurance_enrollment_id = ?",
                    Long.class, current.id());
            if ((payrollRefs != null && payrollRefs > 0) || (declRefs != null && declRefs > 0)) {
                throw invalid("Hồ sơ bảo hiểm cùng ngày đã được sử dụng trong bảng lương/kê khai; không thể ghi đè tự động");
            }
            jdbc.update("""
                    UPDATE employee_insurance_enrollments
                    SET contract_kind = ?, citizenship = ?, pension_recipient = ?,
                        social_insurance = ?, health_insurance = ?, unemployment_insurance = ?,
                        contract_reference = ?, legal_reference = ?, approved_by = ?
                    WHERE id = ?
                    """, contractKind.name(), Citizenship.VIETNAMESE.name(), false,
                    enrolled, enrolled, enrolled, ref, legalReference, approverId, current.id());
            return;
        }

        // Do not overwrite or conflict with a newer enrollment decision already on file.
        List<Long> later = jdbc.queryForList("""
                SELECT id FROM employee_insurance_enrollments
                WHERE user_id = ? AND effective_from > ?
                """, Long.class, user.getId(), effectiveFrom);
        if (!later.isEmpty()) {
            return;
        }

        // Skip inserting a duplicate version if the current active enrollment already matches.
        List<String> latestKinds = jdbc.queryForList("""
                SELECT contract_kind FROM employee_insurance_enrollments
                WHERE user_id = ? AND effective_from < ?
                ORDER BY effective_from DESC LIMIT 1
                """, String.class, user.getId(), effectiveFrom);
        if (!latestKinds.isEmpty() && contractKind.name().equals(latestKinds.get(0))) {
            return;
        }

        closePrevious("employee_insurance_enrollments", "user_id = ?", user.getId(), effectiveFrom);
        jdbc.update("""
                INSERT INTO employee_insurance_enrollments
                  (user_id, effective_from, effective_to, contract_kind, citizenship, pension_recipient,
                   contract_start_date, contract_end_date, social_insurance, health_insurance,
                   unemployment_insurance, contract_reference, legal_reference, approved_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, user.getId(), effectiveFrom, null, contractKind.name(), Citizenship.VIETNAMESE.name(),
                false, effectiveFrom, null, enrolled, enrolled, enrolled, ref, legalReference, approverId);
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

    /** Company policy is readable by its authorized viewers; personal salary remains scoped separately. */
    public List<RoleCompensationPolicyView> ownAllowanceHistory(Long userId) {
        return jdbc.query(ROLE_POLICY_SELECT + """
                JOIN employment_assignment_versions e
                  ON e.role_id = a.role_id AND e.role_level = a.role_level
                 AND (a.domain = e.domain OR a.domain = 'ALL')
                WHERE e.user_id = ?
                ORDER BY a.effective_from DESC, a.id DESC
                """, ROLE_POLICY_MAPPER, userId);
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

    private static final String ROLE_POLICY_SELECT = """
            SELECT a.id, a.role_id, sr.role_code, sr.role_name, a.role_level, a.domain,
                   a.min_base_salary, a.reference_base_salary, a.max_base_salary,
                   a.monthly_amount, a.included_in_insurance_basis,
                   a.effective_from, a.effective_to, a.decision_reference, a.legal_reference,
                   a.approved_by, a.source_policy_id, p.title AS source_policy_title, a.notes
            FROM role_compensation_policies a
            JOIN system_roles sr ON sr.id = a.role_id
            LEFT JOIN policies p ON p.id = a.source_policy_id
            """;

    private static final org.springframework.jdbc.core.RowMapper<RoleCompensationPolicyView> ROLE_POLICY_MAPPER =
            (rs, rowNum) -> new RoleCompensationPolicyView(
                    rs.getLong("id"),
                    rs.getLong("role_id"),
                    rs.getString("role_code"),
                    rs.getString("role_name"),
                    rs.getInt("role_level"),
                    rs.getString("domain"),
                    rs.getBigDecimal("min_base_salary"),
                    rs.getBigDecimal("reference_base_salary"),
                    rs.getBigDecimal("max_base_salary"),
                    rs.getBigDecimal("monthly_amount"),
                    rs.getBoolean("included_in_insurance_basis"),
                    rs.getDate("effective_from").toLocalDate(),
                    rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                    rs.getString("decision_reference"),
                    rs.getString("legal_reference"),
                    rs.getObject("approved_by", Long.class),
                    rs.getObject("source_policy_id", Long.class),
                    rs.getString("source_policy_title"),
                    rs.getString("notes"));

    private ValidatedRolePolicy validateRolePolicyRequest(RoleCompensationPolicyRequest req, boolean requireEffectiveFrom) {
        if (req == null || (req.roleId() == null && blank(req.roleCode()))
                || (requireEffectiveFrom && req.effectiveFrom() == null)
                || blank(req.decisionReference())) {
            throw invalid("Vai trò hệ thống, ngày hiệu lực và số quyết định là bắt buộc");
        }
        SystemRoleRow roleRow = resolveTargetRole(req.roleId(), req.roleCode());
        int level = req.roleLevel() != null ? req.roleLevel() : 0;
        if (level < 0) {
            throw invalid("Cấp bậc vai trò không hợp lệ");
        }
        String domain = normalizeDomain(req.domain());
        if (!VALID_DOMAINS.contains(domain)) {
            throw invalid("Miền áp dụng chính sách không hợp lệ");
        }
        BigDecimal min = req.minBaseSalary();
        BigDecimal ref = req.referenceBaseSalary();
        BigDecimal max = req.maxBaseSalary();
        if (min != null || ref != null || max != null) {
            if (min == null) min = ref != null ? ref : BigDecimal.ZERO;
            if (ref == null) ref = min;
            if (max == null) max = ref;
            if (min.signum() < 0 || ref.compareTo(min) < 0 || max.compareTo(ref) < 0) {
                throw invalid("Khung lương tham khảo phải thỏa mãn: 0 <= Tối thiểu <= Chuẩn tham khảo <= Tối đa");
            }
        }
        BigDecimal allowance = req.monthlyAllowance() != null ? req.monthlyAllowance() : BigDecimal.ZERO;
        if (allowance.signum() < 0) {
            throw invalid("Phụ cấp cố định hàng tháng không được âm");
        }
        String notes = blank(req.notes()) ? null : req.notes().trim();
        String roleDisplay = roleRow.roleName() + (level > 0 ? " (Bậc " + level + ")" : "");
        return new ValidatedRolePolicy(roleRow.id(), roleRow.roleCode(), roleDisplay, level, domain,
                min, ref, max, allowance, req.effectiveFrom(), req.decisionReference().trim(),
                req.sourcePolicyId(), notes);
    }

    private void ensureRuleMutable(Long ruleId, LocalDate effectiveFrom) {
        Long refs = jdbc.queryForObject("""
                SELECT
                  (SELECT COUNT(*) FROM payroll_lines WHERE allowance_rule_id = ?)
                  + (SELECT COUNT(*) FROM payroll_line_segments WHERE allowance_rule_id = ?)
                  + (SELECT COUNT(*) FROM insurance_monthly_declarations WHERE allowance_rule_id = ?)
                """, Long.class, ruleId, ruleId, ruleId);
        if (refs != null && refs > 0) {
            throw invalid("Chính sách lương của quy chế này đã được dùng tính lương hoặc kê khai bảo hiểm; "
                    + "vui lòng ban hành văn bản sửa đổi mới với ngày hiệu lực sau để không ảnh hưởng nhân sự cũ");
        }
        Long locked = jdbc.queryForObject("""
                SELECT COUNT(*) FROM timesheet_periods
                WHERE `year` = ? AND `month` = ? AND status = 'LOCKED'
                """, Long.class, effectiveFrom.getYear(), effectiveFrom.getMonthValue());
        if (locked != null && locked > 0) {
            throw invalid("Kỳ công tại ngày hiệu lực đã khóa; vui lòng ban hành văn bản sửa đổi từ kỳ mở mới");
        }
    }

    private com.attendance.module.system.model.Policy createLinkedPolicyDocument(
            ValidatedRolePolicy v, String requestedVisibility, User actor) {
        com.attendance.module.system.model.PolicyVisibility visibility =
                "PRIVATE".equalsIgnoreCase(requestedVisibility)
                        ? com.attendance.module.system.model.PolicyVisibility.PRIVATE
                        : com.attendance.module.system.model.PolicyVisibility.PUBLIC;
        com.attendance.module.auth.model.Permission requiredPerm = null;
        if (visibility == com.attendance.module.system.model.PolicyVisibility.PRIVATE) {
            requiredPerm = permissionRepository != null
                    ? permissionRepository.findByCode("contract:salary_read")
                            .or(() -> permissionRepository.findByCode("policy:read"))
                            .orElse(null)
                    : null;
            if (requiredPerm == null) {
                visibility = com.attendance.module.system.model.PolicyVisibility.PUBLIC;
            }
        }
        String domainDisplay = formatDomainDisplay(v.domain());
        String rawTitle = "Quy chế Khung lương & Phụ cấp - " + v.roleDisplayName() + " (" + v.decisionReference() + ")";
        String title = rawTitle.length() > 200 ? rawTitle.substring(0, 200) : rawTitle;
        NumberFormat vnd = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN"));
        String effStr = v.effectiveFrom().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        String salaryBlock = v.minBaseSalary() != null
                ? """
                - Lương tối thiểu tham khảo: %s VNĐ/tháng
                - Lương chuẩn tham khảo: %s VNĐ/tháng
                - Lương tối đa tham khảo: %s VNĐ/tháng
                """.formatted(vnd.format(v.minBaseSalary()), vnd.format(v.referenceBaseSalary()), vnd.format(v.maxBaseSalary()))
                : "- Khung lương tham khảo: chưa quy định riêng\n";
        String content = """
                QUY CHẾ KHUNG LƯƠNG THAM KHẢO VÀ PHỤ CẤP CỐ ĐỊNH
                Số quyết định: %s | Ngày hiệu lực: %s

                Điều 1. Đối tượng áp dụng
                - Vai trò hệ thống: %s
                - Miền nhiệm vụ: %s

                Điều 2. Khung lương cơ bản tham khảo và Phụ cấp cố định hằng tháng
                %s- Phụ cấp cố định hằng tháng: %s VNĐ/tháng (tính vào căn cứ đóng BHXH theo Nghị định 158/2025/NĐ-CP Điều 7).
                %s

                Điều 3. Nguyên tắc bất hồi tố
                Quy chế này chỉ có hiệu lực từ ngày %s trở đi cho tuyển dụng mới, đề xuất điều chỉnh lương và tính phụ cấp; không làm thay đổi mức lương hợp đồng đã phê duyệt hoặc đã nhận của nhân viên cũ.
                """.formatted(
                v.decisionReference(), effStr, v.roleDisplayName(), domainDisplay,
                salaryBlock, vnd.format(v.monthlyAllowance()),
                v.notes() != null ? "- Ghi chú bổ sung: " + v.notes() : "",
                effStr);
        String salarySummary = v.minBaseSalary() != null
                ? vnd.format(v.minBaseSalary()) + " - " + vnd.format(v.maxBaseSalary()) + " VNĐ, "
                : "";
        String summary = ("Khung lương & phụ cấp " + v.roleDisplayName() + " (" + domainDisplay + "): "
                + salarySummary + "phụ cấp " + vnd.format(v.monthlyAllowance()) + " VNĐ/tháng.").trim();
        if (summary.length() > 500) summary = summary.substring(0, 500);

        com.attendance.module.system.model.Policy policy = com.attendance.module.system.model.Policy.builder()
                .title(title)
                .category("TIỀN LƯƠNG")
                .summary(summary)
                .content(content)
                .visibility(visibility)
                .requiredPermission(requiredPerm)
                .effectiveFrom(v.effectiveFrom())
                .isActive(true)
                .createdBy(actor)
                .updatedBy(actor)
                .build();
        com.attendance.module.system.model.Policy saved = policyRepository.save(policy);
        if (policyEmbeddingService != null) {
            try {
                policyEmbeddingService.indexPolicy(saved);
            } catch (Exception ignored) {
            }
        }
        return saved;
    }

    private SystemRoleRow findSystemRoleById(Long roleId) {
        List<SystemRoleRow> rows = jdbc.query(
                "SELECT id, role_code, role_name FROM system_roles WHERE id = ?",
                (rs, rowNum) -> new SystemRoleRow(rs.getLong("id"), rs.getString("role_code"), rs.getString("role_name")),
                roleId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private SystemRoleRow resolveTargetRole(Long roleId, String roleCode) {
        if (roleId != null) {
            SystemRoleRow found = findSystemRoleById(roleId);
            if (found != null) return found;
            throw invalid("Vai trò hệ thống không tồn tại: id=" + roleId);
        }
        if (!blank(roleCode)) {
            String trimmed = roleCode.trim().toUpperCase(Locale.ROOT);
            List<String> candidates = switch (trimmed) {
                case "ROLE_STAFF" -> List.of("ROLE_STAFF", "ROLE_EMPLOYEE");
                case "ROLE_EMPLOYEE" -> List.of("ROLE_EMPLOYEE", "ROLE_STAFF");
                case "ROLE_MANAGER" -> List.of("ROLE_MANAGER", "ROLE_LINE_MANAGER");
                case "ROLE_LINE_MANAGER" -> List.of("ROLE_LINE_MANAGER", "ROLE_MANAGER");
                case "ROLE_DIRECTOR" -> List.of("ROLE_DIRECTOR", "ROLE_EXECUTIVE");
                case "ROLE_EXECUTIVE" -> List.of("ROLE_EXECUTIVE", "ROLE_DIRECTOR");
                default -> List.of(trimmed);
            };
            for (String candidate : candidates) {
                List<SystemRoleRow> rows = jdbc.query(
                        "SELECT id, role_code, role_name FROM system_roles WHERE UPPER(role_code) = ? LIMIT 1",
                        (rs, rowNum) -> new SystemRoleRow(rs.getLong("id"), rs.getString("role_code"), rs.getString("role_name")),
                        candidate);
                if (!rows.isEmpty()) {
                    return rows.get(0);
                }
            }
        }
        throw invalid("Không tìm thấy vai trò hệ thống phù hợp trong cơ sở dữ liệu");
    }

    public Long resolveDefaultEntryRoleId(String employmentStatus) {
        if ("INTERN".equalsIgnoreCase(employmentStatus)) {
            List<Long> internIds = jdbc.queryForList("""
                    SELECT sr.id FROM system_roles sr
                    WHERE UPPER(sr.role_code) = 'ROLE_INTERN'
                    ORDER BY sr.id ASC LIMIT 1
                    """, Long.class);
            if (!internIds.isEmpty()) {
                return internIds.get(0);
            }
        }
        List<Long> entryIds = jdbc.queryForList("""
                SELECT sr.id FROM system_roles sr
                WHERE UPPER(sr.role_code) IN ('ROLE_STAFF', 'ROLE_EMPLOYEE')
                ORDER BY (EXISTS (SELECT 1 FROM user_roles ur WHERE ur.role_id = sr.id)
                       OR EXISTS (SELECT 1 FROM role_compensation_policies p WHERE p.role_id = sr.id)) DESC,
                         sr.id ASC
                LIMIT 1
                """, Long.class);
        if (!entryIds.isEmpty()) {
            return entryIds.get(0);
        }
        List<Long> fallback = jdbc.queryForList(
                "SELECT id FROM system_roles WHERE role_code <> 'ROLE_SUPER_ADMIN' ORDER BY id ASC LIMIT 1", Long.class);
        return fallback.isEmpty() ? null : fallback.get(0);
    }

    private RoleAndLevel resolveUserRoleAndLevel(User user) {
        if (user != null && user.getId() != null) {
            List<RoleAndLevel> rows = jdbc.query("""
                    SELECT ur.role_id, ur.level
                    FROM user_roles ur
                    WHERE ur.user_id = ?
                    ORDER BY ur.level DESC, ur.role_id DESC LIMIT 1
                    """, (rs, rowNum) -> new RoleAndLevel(rs.getLong(1), rs.getInt(2)),
                    user.getId());
            if (!rows.isEmpty()) {
                return rows.get(0);
            }
        }
        if (user != null && !blank(user.getRole())) {
            SystemRoleRow sr = resolveTargetRole(null, user.getRole());
            return new RoleAndLevel(sr.id(), 0);
        }
        Long defaultId = resolveDefaultEntryRoleId(null);
        if (defaultId == null) {
            throw invalid("Chưa cấu hình vai trò hệ thống cơ bản");
        }
        return new RoleAndLevel(defaultId, 0);
    }

    private String normalizeDomain(String domain) {
        return blank(domain) ? "ALL" : domain.trim().toUpperCase(Locale.ROOT);
    }

    private boolean amountsEqual(BigDecimal left, BigDecimal right) {
        if (left == null && right == null) return true;
        if (left == null || right == null) return false;
        return left.compareTo(right) == 0;
    }

    private String formatDomainDisplay(String domain) {
        return switch (domain) {
            case "GENERAL" -> "Điều hành chung";
            case "HR" -> "Quản trị nhân sự";
            case "PAYROLL" -> "Tiền lương và phúc lợi";
            case "BUSINESS" -> "Kinh doanh và vận hành";
            case "TECH" -> "Kỹ thuật và công nghệ";
            default -> "Toàn công ty";
        };
    }

    private record ValidatedRolePolicy(Long roleId, String roleCode, String roleDisplayName, int roleLevel, String domain,
            BigDecimal minBaseSalary, BigDecimal referenceBaseSalary, BigDecimal maxBaseSalary,
            BigDecimal monthlyAllowance, LocalDate effectiveFrom, String decisionReference,
            Long sourcePolicyId, String notes) {}

    private record ExistingRuleRow(Long id, Long sourcePolicyId, BigDecimal minBaseSalary,
            BigDecimal referenceBaseSalary, BigDecimal maxBaseSalary, BigDecimal monthlyAllowance,
            String decisionReference, String notes) {}

    private record RoleAndLevel(Long roleId, int roleLevel) {}

    private record SystemRoleRow(Long id, String roleCode, String roleName) {}

    private record RoleLevelCountRow(Long roleId, int level, long count) {}

    private record RoleLevelPair(Long roleId, int roleLevel) {}

    private record BranchWageRow(BigDecimal minimumWage, LocalDate effectiveFrom) {}

    private record EnrollmentRow(Long id, String contractKind) {}
}
