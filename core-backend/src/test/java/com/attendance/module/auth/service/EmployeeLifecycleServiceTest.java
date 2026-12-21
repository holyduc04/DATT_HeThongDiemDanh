package com.attendance.module.auth.service;

import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.SystemRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.payroll.service.CompensationAdministrationService;
import com.attendance.module.payroll.service.CompensationPolicyService;
import com.attendance.module.schedule.service.DefaultShiftScheduleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class EmployeeLifecycleServiceTest {

    private SystemRoleRepository systemRoleRepository;
    private RbacService rbacService;
    private EmploymentProfileRepository employmentProfileRepository;
    private CompensationAdministrationService compensationAdmin;
    private AnnualLeaveService annualLeaveService;
    private DefaultShiftScheduleService defaultShiftScheduleService;
    private OrganizationGraphService organizationGraphService;
    private EmployeeLifecycleService lifecycleService;

    private JdbcTemplate jdbc;
    private CompensationAdministrationService realCompensationAdmin;

    @BeforeEach
    void setUp() {
        systemRoleRepository = mock(SystemRoleRepository.class);
        rbacService = mock(RbacService.class);
        employmentProfileRepository = mock(EmploymentProfileRepository.class);
        compensationAdmin = mock(CompensationAdministrationService.class);
        annualLeaveService = mock(AnnualLeaveService.class);
        defaultShiftScheduleService = mock(DefaultShiftScheduleService.class);
        organizationGraphService = mock(OrganizationGraphService.class);

        lifecycleService = new EmployeeLifecycleService(
                systemRoleRepository,
                rbacService,
                employmentProfileRepository,
                compensationAdmin);
        ReflectionTestUtils.setField(lifecycleService, "annualLeaveService", annualLeaveService);
        ReflectionTestUtils.setField(lifecycleService, "defaultShiftScheduleService", defaultShiftScheduleService);
        ReflectionTestUtils.setField(lifecycleService, "organizationGraphService", organizationGraphService);

        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:emp_lifecycle_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        jdbc = new JdbcTemplate(ds);

        jdbc.execute("CREATE TABLE compensation_policy_locks (id INT PRIMARY KEY)");
        jdbc.execute("INSERT INTO compensation_policy_locks (id) VALUES (1)");
        jdbc.execute("""
                CREATE TABLE employee_insurance_enrollments (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    effective_from DATE NOT NULL,
                    effective_to DATE NULL,
                    contract_kind VARCHAR(32) NOT NULL,
                    citizenship VARCHAR(20) NOT NULL,
                    pension_recipient BOOLEAN NOT NULL,
                    contract_start_date DATE NOT NULL,
                    contract_end_date DATE NULL,
                    social_insurance BOOLEAN NOT NULL,
                    health_insurance BOOLEAN NOT NULL,
                    unemployment_insurance BOOLEAN NOT NULL,
                    contract_reference VARCHAR(255) NOT NULL,
                    legal_reference VARCHAR(500) NOT NULL,
                    approved_by BIGINT NOT NULL
                )
                """);
        jdbc.execute("CREATE TABLE payroll_lines (id BIGINT AUTO_INCREMENT PRIMARY KEY, insurance_enrollment_id BIGINT)");
        jdbc.execute("CREATE TABLE insurance_monthly_declarations (id BIGINT AUTO_INCREMENT PRIMARY KEY, insurance_enrollment_id BIGINT)");

        realCompensationAdmin = new CompensationAdministrationService(
                jdbc,
                mock(ContractSalaryVersionRepository.class),
                mock(UserRepository.class),
                mock(JobTitleRepository.class),
                mock(CompensationPolicyService.class));
    }

    @Test
    void onboardActiveEmployeeInitializesAllDerivedDataAndInvalidatesGraph() {
        User operator = User.builder().id(1L).build();
        User saved = User.builder().id(101L).employeeCode("TECH-001").fullName("Nguyen A").build();
        User source = User.builder()
                .initialBaseSalary(new BigDecimal("15000000"))
                .salaryDecisionReference("HDLD-2026-101")
                .annualLeaveCategory("NORMAL")
                .initialAnnualLeaveDays(12)
                .build();
        LocalDate start = LocalDate.of(2026, 12, 1);

        when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(5L).roleCode(UserRole.EMPLOYEE.value()).build()));

        lifecycleService.onboardNewEmployee(saved, source, operator, start, EmploymentStatus.ACTIVE);

        verify(rbacService).assignRolesToUser(1L, 101L, Set.of(5L), operator);
        verify(compensationAdmin).recordAssignment(saved, operator, start);
        verify(compensationAdmin).recordInitialSalary(saved, new BigDecimal("15000000"), start, "HDLD-2026-101", operator);
        verify(employmentProfileRepository).save(any(EmploymentProfile.class));
        verify(compensationAdmin).ensureDefaultInsuranceEnrollment(saved, EmploymentStatus.ACTIVE, start, "HDLD-2026-101", operator);
        verify(annualLeaveService).initializeOnOnboarding(101L, start, "NORMAL", 12, 1L);
        verify(defaultShiftScheduleService).assignDefaultShiftsForNewUserAsync(101L, 1L);
        verify(organizationGraphService).invalidate();
    }

    @Test
    void reconcileTransitionRecordsAssignmentWhenOnlyDepartmentChanges() {
        User operator = User.builder().id(1L).build();
        Branch branch = Branch.builder().id(4L).build();
        JobTitle title = JobTitle.builder().id(10L).build();
        Department newDept = Department.builder().id(22L).domain("TECH").branch(branch).build();
        User updated = User.builder().id(202L).branch(branch).jobTitleEntity(title).departmentEntity(newDept).build();

        lifecycleService.reconcileEmployeeTransition(updated, 10L, 21L, 4L, null, operator);

        verify(compensationAdmin).recordAssignment(eq(updated), eq(operator), eq(LocalDate.now()));
        verify(organizationGraphService).invalidate();
    }

    @Test
    void reconcileInternToActivePromotesInsuranceAndInitializesLeaveFromToday() {
        User operator = User.builder().id(1L).build();
        User updated = User.builder().id(303L).employeeCode("INT-303").build();
        EmploymentProfile profile = EmploymentProfile.builder()
                .userId(303L)
                .employmentStatus(EmploymentStatus.INTERN)
                .startDate(LocalDate.of(2026, 9, 1))
                .annualLeaveCategory("NORMAL")
                .notes("CHÍNH SÁCH ĐẶC BIỆT: Kích hoạt quyền check-in/out linh hoạt trước khi hết ca")
                .build();

        when(employmentProfileRepository.findByUserId(303L)).thenReturn(Optional.of(profile));

        lifecycleService.reconcileEmployeeTransition(updated, null, null, null, EmploymentStatus.ACTIVE, operator);

        assertEquals(EmploymentStatus.ACTIVE, profile.getEmploymentStatus());
        assertNull(profile.getNotes());
        verify(employmentProfileRepository).save(profile);
        verify(compensationAdmin).ensureDefaultInsuranceEnrollment(updated, EmploymentStatus.ACTIVE, LocalDate.now(), null, operator);
        verify(annualLeaveService).initializeOnOnboarding(303L, LocalDate.now(), "NORMAL", null, 1L);
        verify(organizationGraphService).invalidate();
    }

    @Test
    void ensureDefaultInsuranceEnrollmentHandlesActiveProbationInternAndTransitions() {
        User operator = User.builder().id(1L).build();
        User intern = User.builder().id(401L).employeeCode("INT-01").build();
        User emp = User.builder().id(402L).employeeCode("NV-02").build();
        LocalDate day1 = LocalDate.of(2026, 10, 1);
        LocalDate day2 = LocalDate.of(2026, 12, 1);

        // INTERN is skipped by default
        realCompensationAdmin.ensureDefaultInsuranceEnrollment(intern, EmploymentStatus.INTERN, day1, null, operator);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM employee_insurance_enrollments WHERE user_id = 401", Integer.class));

        // PROBATION creates SEPARATE_PROBATION (not enrolled)
        realCompensationAdmin.ensureDefaultInsuranceEnrollment(emp, EmploymentStatus.PROBATION, day1, null, operator);
        Map<String, Object> probRow = jdbc.queryForMap("SELECT * FROM employee_insurance_enrollments WHERE user_id = 402");
        assertEquals("SEPARATE_PROBATION", probRow.get("contract_kind"));
        assertEquals("VIETNAMESE", probRow.get("citizenship"));
        assertEquals(false, probRow.get("pension_recipient"));
        assertEquals(false, probRow.get("social_insurance"));
        assertEquals("HDTV-NV-02", probRow.get("contract_reference"));

        // Idempotent call does not duplicate
        realCompensationAdmin.ensureDefaultInsuranceEnrollment(emp, EmploymentStatus.PROBATION, day1, null, operator);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM employee_insurance_enrollments WHERE user_id = 402", Integer.class));

        // Later-day PROBATION -> ACTIVE closes previous and creates LABOR_CONTRACT
        realCompensationAdmin.ensureDefaultInsuranceEnrollment(emp, EmploymentStatus.ACTIVE, day2, "HDLD-NV-02", operator);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM employee_insurance_enrollments WHERE user_id = 402 ORDER BY effective_from ASC");
        assertEquals(2, rows.size());
        assertEquals(day2.minusDays(1), ((java.sql.Date) rows.get(0).get("effective_to")).toLocalDate());
        assertEquals("LABOR_CONTRACT", rows.get(1).get("contract_kind"));
        assertEquals(true, rows.get(1).get("social_insurance"));
        assertEquals(true, rows.get(1).get("health_insurance"));
        assertEquals(true, rows.get(1).get("unemployment_insurance"));
        assertEquals("HDLD-NV-02", rows.get(1).get("contract_reference"));
    }

    @Test
    void ensureDefaultInsuranceEnrollmentUpdatesSameDayOnlyWhenUnreferenced() {
        User operator = User.builder().id(1L).build();
        User emp = User.builder().id(501L).employeeCode("NV-05").build();
        LocalDate today = LocalDate.of(2026, 12, 19);

        realCompensationAdmin.ensureDefaultInsuranceEnrollment(emp, EmploymentStatus.PROBATION, today, null, operator);
        realCompensationAdmin.ensureDefaultInsuranceEnrollment(emp, EmploymentStatus.ACTIVE, today, null, operator);

        Map<String, Object> updated = jdbc.queryForMap("SELECT * FROM employee_insurance_enrollments WHERE user_id = 501");
        assertEquals("LABOR_CONTRACT", updated.get("contract_kind"));
        assertEquals(true, updated.get("social_insurance"));
        assertEquals("HDLD-NV-05", updated.get("contract_reference"));

        // Once referenced by payroll_lines, refuse overwriting in place
        jdbc.update("INSERT INTO payroll_lines (insurance_enrollment_id) VALUES (?)", updated.get("id"));
        AppException ex = assertThrows(AppException.class, () ->
                realCompensationAdmin.ensureDefaultInsuranceEnrollment(emp, EmploymentStatus.PROBATION, today, null, operator));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
    }
}
