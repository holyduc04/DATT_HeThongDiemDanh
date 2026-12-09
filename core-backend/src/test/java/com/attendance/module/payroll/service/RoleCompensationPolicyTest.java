package com.attendance.module.payroll.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.service.DocumentParserService;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RoleCompensationPolicyTest {

    private JdbcTemplate jdbc;
    private ContractSalaryVersionRepository salaryVersions;
    private UserRepository users;
    private JobTitleRepository jobTitles;
    private PolicyRepository policyRepository;
    private CompensationPolicyService policyService;
    private CompensationAdministrationService adminService;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:role_comp_policy_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        jdbc = new JdbcTemplate(ds);

        jdbc.execute("CREATE TABLE compensation_policy_locks (id INT PRIMARY KEY)");
        jdbc.execute("INSERT INTO compensation_policy_locks (id) VALUES (1)");
        jdbc.execute("CREATE TABLE timesheet_periods (id BIGINT AUTO_INCREMENT PRIMARY KEY, `year` INT, `month` INT, status VARCHAR(30))");
        jdbc.execute("CREATE TABLE system_roles (id BIGINT PRIMARY KEY, role_code VARCHAR(50), role_name VARCHAR(255))");
        jdbc.execute("""
                INSERT INTO system_roles (id, role_code, role_name) VALUES
                (5, 'ROLE_EMPLOYEE', 'Nhân viên tiêu chuẩn'),
                (12, 'ROLE_INTERN', 'Thực tập sinh'),
                (99, 'ROLE_CUSTOM_QA', 'Chuyên viên Kiểm thử Riêng')
                """);
        jdbc.execute("CREATE TABLE user_roles (user_id BIGINT NOT NULL, role_id BIGINT NOT NULL, level INT NOT NULL DEFAULT 0, PRIMARY KEY (user_id, role_id))");
        jdbc.execute("CREATE TABLE policies (id BIGINT AUTO_INCREMENT PRIMARY KEY, title VARCHAR(200), category VARCHAR(80), summary VARCHAR(500), content CLOB, visibility VARCHAR(20), effective_from DATE, effective_to DATE, is_active BOOLEAN)");
        jdbc.execute("""
                CREATE TABLE role_compensation_policies (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    role_id BIGINT NOT NULL,
                    role_level INT NOT NULL DEFAULT 0,
                    domain VARCHAR(50) NOT NULL DEFAULT 'ALL',
                    min_base_salary DECIMAL(15,2) NULL,
                    reference_base_salary DECIMAL(15,2) NULL,
                    max_base_salary DECIMAL(15,2) NULL,
                    monthly_amount DECIMAL(15,2) NOT NULL,
                    included_in_insurance_basis BOOLEAN NOT NULL DEFAULT TRUE,
                    effective_from DATE NOT NULL,
                    effective_to DATE NULL,
                    decision_reference VARCHAR(255) NOT NULL,
                    legal_reference VARCHAR(500) NOT NULL,
                    approved_by BIGINT NULL,
                    source_policy_id BIGINT NULL,
                    notes VARCHAR(500) NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE employment_assignment_versions (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    job_title_id BIGINT NULL,
                    role_id BIGINT NOT NULL,
                    role_level INT NOT NULL DEFAULT 0,
                    branch_id BIGINT NOT NULL,
                    domain VARCHAR(50) NOT NULL,
                    effective_from DATE NOT NULL,
                    effective_to DATE NULL,
                    decision_reference VARCHAR(255) NOT NULL,
                    recorded_by BIGINT NULL
                )
                """);
        jdbc.execute("CREATE TABLE branch_wage_rules (id BIGINT AUTO_INCREMENT PRIMARY KEY, branch_id BIGINT, minimum_monthly_wage DECIMAL(15,2), unemployment_maximum_basis DECIMAL(15,2), effective_from DATE, effective_to DATE)");
        jdbc.execute("CREATE TABLE statutory_insurance_rules (id BIGINT AUTO_INCREMENT PRIMARY KEY, employee_social_rate DECIMAL(6,4), employee_health_rate DECIMAL(6,4), employee_unemployment_rate DECIMAL(6,4), employer_social_rate DECIMAL(6,4), employer_health_rate DECIMAL(6,4), employer_unemployment_rate DECIMAL(6,4), social_health_maximum_basis DECIMAL(15,2), effective_from DATE, effective_to DATE)");
        jdbc.execute("CREATE TABLE employee_insurance_enrollments (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, effective_from DATE, effective_to DATE, social_insurance BOOLEAN, health_insurance BOOLEAN, unemployment_insurance BOOLEAN)");
        jdbc.execute("CREATE TABLE payroll_lines (id BIGINT AUTO_INCREMENT PRIMARY KEY, allowance_rule_id BIGINT)");
        jdbc.execute("CREATE TABLE payroll_line_segments (id BIGINT AUTO_INCREMENT PRIMARY KEY, allowance_rule_id BIGINT, assignment_version_id BIGINT)");
        jdbc.execute("CREATE TABLE insurance_monthly_declarations (id BIGINT AUTO_INCREMENT PRIMARY KEY, allowance_rule_id BIGINT)");

        jdbc.execute("""
                INSERT INTO policies (id, title, category, visibility, effective_from, is_active)
                VALUES (1, 'Quy chế Lương 2026', 'TIỀN LƯƠNG', 'PUBLIC', '2026-10-01', TRUE)
                """);
        jdbc.execute("""
                INSERT INTO role_compensation_policies
                  (role_id, role_level, domain, min_base_salary, reference_base_salary, max_base_salary, monthly_amount,
                   included_in_insurance_basis, effective_from, effective_to, decision_reference, legal_reference, approved_by, source_policy_id)
                VALUES
                  (5, 0, 'ALL', 8000000, 10000000, 18000000, 0, TRUE, '2026-10-01', NULL, 'QD-DEMO-KL-2026-01', 'ND 158', 1, 1),
                  (5, 0, 'PAYROLL', 8000000, 10000000, 18000000, 1000000, TRUE, '2026-10-01', NULL, 'QD-DEMO-KL-2026-01', 'ND 158', 1, 1)
                """);
        jdbc.execute("""
                INSERT INTO branch_wage_rules (branch_id, minimum_monthly_wage, unemployment_maximum_basis, effective_from, effective_to)
                VALUES (8, 5310000.00, 106200000.00, '2026-10-01', NULL)
                """);
        jdbc.execute("""
                INSERT INTO statutory_insurance_rules (employee_social_rate, employee_health_rate, employee_unemployment_rate,
                    employer_social_rate, employer_health_rate, employer_unemployment_rate, social_health_maximum_basis, effective_from, effective_to)
                VALUES (0.0800, 0.0150, 0.0100, 0.1750, 0.0300, 0.0100, 46800000.00, '2026-10-01', NULL)
                """);

        salaryVersions = mock(ContractSalaryVersionRepository.class);
        users = mock(UserRepository.class);
        jobTitles = mock(JobTitleRepository.class);
        policyRepository = mock(PolicyRepository.class);
        when(policyRepository.existsById(1L)).thenReturn(true);
        when(policyRepository.save(any(Policy.class))).thenAnswer(inv -> {
            Policy p = inv.getArgument(0);
            if (p.getId() == null) p.setId(99L);
            jdbc.update("""
                    INSERT INTO policies (id, title, category, visibility, effective_from, is_active)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, p.getId(), p.getTitle(), p.getCategory(), p.getVisibility().name(), p.getEffectiveFrom(), true);
            return p;
        });

        policyService = new CompensationPolicyService(salaryVersions, jdbc);
        adminService = new CompensationAdministrationService(jdbc, salaryVersions, users, jobTitles, policyService);
        ReflectionTestUtils.setField(adminService, "policyRepository", policyRepository);
    }

    @Test
    void dynamicallyDiscoversRolesFromSystemRolesAndSupportsCustomRoles() {
        User hr = User.builder().id(1304L).fullName("HR").build();
        var options = adminService.listRoleOptions();
        assertTrue(options.stream().anyMatch(o -> Long.valueOf(99L).equals(o.roleId()) && "ROLE_CUSTOM_QA".equals(o.roleCode())));

        var created = adminService.publishRoleCompensationPolicy(
                new CompensationAdministrationService.RoleCompensationPolicyRequest(
                        99L, null, 0, "TECH",
                        new BigDecimal("14000000"), new BigDecimal("17000000"), new BigDecimal("24000000"),
                        new BigDecimal("1200000"),
                        LocalDate.of(2026, 12, 1),
                        "QD-QA-01", null, "Custom role policy", true, "PUBLIC"),
                hr);
        assertEquals(99L, created.roleId());
        assertEquals("ROLE_CUSTOM_QA", created.roleCode());
        var resolved = adminService.resolveRoleCompensation(99L, 0, null, null, "TECH", LocalDate.of(2026, 12, 10), 8L);
        assertEquals(0, new BigDecimal("17000000").compareTo(resolved.referenceBaseSalary()));
        assertEquals(0, new BigDecimal("1200000").compareTo(resolved.monthlyAllowance()));
    }

    @Test
    void publishingNewBenchmarkVersionClosesPreviousAndLeavesExistingContractSalaryIntact() {
        User hr = User.builder().id(1304L).fullName("HR").build();
        User oldEmployee = User.builder()
                .id(50L)
                .branch(Branch.builder().id(8L).build())
                .departmentEntity(Department.builder().id(1L).domain("TECH").build())
                .build();
        when(users.findById(50L)).thenReturn(Optional.of(oldEmployee));
        jdbc.update("""
                INSERT INTO employment_assignment_versions (user_id, job_title_id, role_id, role_level, branch_id, domain, effective_from, decision_reference, recorded_by)
                VALUES (50, 999, 5, 0, 8, 'TECH', '2026-10-01', 'INIT', 1)
                """);
        jdbc.update("""
                INSERT INTO employee_insurance_enrollments (user_id, effective_from, social_insurance, health_insurance, unemployment_insurance)
                VALUES (50, '2026-10-01', TRUE, TRUE, TRUE)
                """);
        ContractSalaryVersion existingContract = ContractSalaryVersion.builder()
                .id(10L)
                .userId(50L)
                .versionNumber(1)
                .baseSalary(new BigDecimal("12500000"))
                .status(com.attendance.enums.ContractSalaryVersionStatus.ACTIVE)
                .effectiveDate(LocalDate.of(2026, 10, 1))
                .approvedBy(1L)
                .approvedAt(LocalDateTime.now())
                .build();
        when(salaryVersions.findEffectiveApproved(50L, LocalDate.of(2026, 11, 15)))
                .thenReturn(List.of(existingContract));
        when(salaryVersions.findEffectiveApproved(50L, LocalDate.of(2027, 1, 15)))
                .thenReturn(List.of(existingContract));

        adminService.publishRoleCompensationPolicy(
                new CompensationAdministrationService.RoleCompensationPolicyRequest(
                        5L, null, 0, "ALL",
                        new BigDecimal("11000000"), new BigDecimal("15000000"), new BigDecimal("22000000"),
                        new BigDecimal("500000"),
                        LocalDate.of(2027, 1, 1),
                        "QD-2027-01",
                        null,
                        "Điều chỉnh khung 2027",
                        true,
                        "PUBLIC"),
                hr);

        // New user creation resolves dynamically to ROLE_EMPLOYEE (id=5 on this machine)
        var oldResolved = adminService.resolveRoleCompensation(null, null, null, "ACTIVE", "TECH", LocalDate.of(2026, 12, 1), 8L);
        assertEquals(5L, oldResolved.roleId());
        assertEquals(0, new BigDecimal("10000000").compareTo(oldResolved.referenceBaseSalary()));
        assertEquals(0, new BigDecimal("5310000").compareTo(oldResolved.branchMinimumWage()));

        var newResolved = adminService.resolveRoleCompensation(5L, 0, null, null, "TECH", LocalDate.of(2027, 1, 10), 8L);
        assertEquals(0, new BigDecimal("15000000").compareTo(newResolved.referenceBaseSalary()));
        assertEquals(0, new BigDecimal("500000").compareTo(newResolved.monthlyAllowance()));
        assertEquals(99L, newResolved.sourcePolicyId());

        // Existing employee's contract salary stays 12,500,000; allowance follows role_compensation_policies
        var oldPeriodComp = policyService.resolveAt(oldEmployee, LocalDate.of(2026, 11, 15));
        assertEquals(0, new BigDecimal("12500000").compareTo(oldPeriodComp.baseSalary()));
        assertEquals(0, BigDecimal.ZERO.compareTo(oldPeriodComp.allowance()));

        var newPeriodComp = policyService.resolveAt(oldEmployee, LocalDate.of(2027, 1, 15));
        assertEquals(0, new BigDecimal("12500000").compareTo(newPeriodComp.baseSalary()));
        assertEquals(0, new BigDecimal("500000").compareTo(newPeriodComp.allowance()));
    }

    @Test
    void blocksInPlaceModificationOfPolicyRuleAlreadyUsedByPayroll() {
        jdbc.update("INSERT INTO payroll_lines (allowance_rule_id) SELECT id FROM role_compensation_policies WHERE role_id = 5 AND domain = 'ALL'");
        Policy existingPolicy = Policy.builder()
                .id(1L)
                .title("Quy chế Lương 2026")
                .category("TIỀN LƯƠNG")
                .visibility(PolicyVisibility.PUBLIC)
                .effectiveFrom(LocalDate.of(2026, 10, 1))
                .build();

        AppException ex = assertThrows(AppException.class, () -> adminService.syncRolePoliciesFromPolicy(
                existingPolicy,
                List.of(new CompensationAdministrationService.RoleCompensationPolicyRequest(
                        5L, null, 0, "ALL",
                        new BigDecimal("9000000"), new BigDecimal("12000000"), new BigDecimal("20000000"),
                        new BigDecimal("300000"),
                        LocalDate.of(2026, 10, 1),
                        "QD-EDIT",
                        1L,
                        null,
                        false,
                        null)),
                User.builder().id(1304L).build()));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("đã được dùng tính lương"));
    }

    @Test
    void documentParserExtractsRoleCompensationLinesFromVietnameseText() {
        DocumentParserService parser = new DocumentParserService();
        String text = """
                QUY CHẾ TIỀN LƯƠNG
                Số quyết định: QD-2026-09 | Hiệu lực từ ngày 01/12/2026
                - Nhân viên (bậc 0, toàn công ty): tối thiểu 9.000.000 VNĐ/tháng, chuẩn tham khảo 12.000.000 VNĐ/tháng, tối đa 20.000.000 VNĐ/tháng, phụ cấp cố định 500.000 VNĐ/tháng.
                - Thực tập sinh (bậc 0, toàn công ty): tối thiểu 4 triệu, chuẩn tham khảo 5 triệu, tối đa 7 triệu, phụ cấp 0 đồng.
                """;
        var extracted = parser.extractRoleCompensationFromText(text);
        assertEquals(2, extracted.size());
        assertEquals("ROLE_STAFF", extracted.get(0).roleCode());
        assertEquals(0, new BigDecimal("9000000").compareTo(extracted.get(0).minBaseSalary()));
        assertEquals(0, new BigDecimal("12000000").compareTo(extracted.get(0).referenceBaseSalary()));
        assertEquals(0, new BigDecimal("20000000").compareTo(extracted.get(0).maxBaseSalary()));
        assertEquals(0, new BigDecimal("500000").compareTo(extracted.get(0).monthlyAllowance()));
        assertEquals("ROLE_INTERN", extracted.get(1).roleCode());
        assertEquals(0, new BigDecimal("5000000").compareTo(extracted.get(1).referenceBaseSalary()));
    }

    @Test
    void domainSpecificAllowanceInheritsAllDomainSalaryBenchmarksWhenBlank() {
        jdbc.update("""
                INSERT INTO role_compensation_policies
                  (role_id, role_level, domain, min_base_salary, reference_base_salary, max_base_salary, monthly_amount,
                   included_in_insurance_basis, effective_from, effective_to, decision_reference, legal_reference, approved_by, source_policy_id)
                VALUES
                  (5, 0, 'BUSINESS', NULL, NULL, NULL, 500000, TRUE, '2026-10-01', NULL, 'QD-BIZ-PC', 'ND 158', 1, NULL)
                """);

        var resolved = adminService.resolveRoleCompensation(5L, 0, null, null, "BUSINESS", LocalDate.of(2026, 11, 15), 8L);

        assertEquals("BUSINESS", resolved.domain());
        assertEquals(0, new BigDecimal("500000").compareTo(resolved.monthlyAllowance()));
        assertEquals(0, new BigDecimal("8000000").compareTo(resolved.minBaseSalary()));
        assertEquals(0, new BigDecimal("10000000").compareTo(resolved.referenceBaseSalary()));
        assertEquals(0, new BigDecimal("18000000").compareTo(resolved.maxBaseSalary()));
        assertEquals(1L, resolved.sourcePolicyId());
    }
}
