package com.attendance.controller;

import com.attendance.module.auth.controller.AdminController;

import com.attendance.enums.UserRole;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.SystemRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.AppUrlService;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.auth.service.PasswordResetTokenService;
import com.attendance.module.auth.service.RbacService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminControllerCreateUserTest {

    @InjectMocks private AdminController controller;
    @Mock private UserRepository userRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private SystemRoleRepository systemRoleRepository;
    @Mock private JobTitleRepository jobTitleRepository;
    @Mock private AuthenticatedUserService authenticatedUserService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private PasswordResetTokenService passwordResetTokenService;
    @Mock private AppUrlService appUrlService;
    @Mock private EmailService emailService;
    @Mock private AuditLogService auditLogService;
    @Mock private DataScopeService dataScopeService;
    @Mock private RbacService rbacService;
    @Mock private com.attendance.module.payroll.repository.EmploymentProfileRepository employmentProfileRepository;
    @Mock private com.attendance.module.payroll.service.CompensationAdministrationService compensationAdministrationService;
    @Mock private com.attendance.module.system.service.MailProvisioningService mailProvisioningService;
    @Mock private com.attendance.module.auth.repository.DepartmentRepository departmentRepository;
    @Mock private com.attendance.module.attendance.service.FaceAiClient faceAiClient;
    @Mock private com.attendance.module.system.service.FileStorageService fileStorageService;
    @Mock private HttpServletRequest request;
    private com.attendance.module.auth.service.EmployeeLifecycleService employeeLifecycleService;

    @org.junit.jupiter.api.BeforeEach
    void wireLifecycleService() {
        employeeLifecycleService = new com.attendance.module.auth.service.EmployeeLifecycleService(
                systemRoleRepository,
                rbacService,
                employmentProfileRepository,
                compensationAdministrationService);
        org.springframework.test.util.ReflectionTestUtils.setField(
                controller, "employeeLifecycleService", employeeLifecycleService);
    }

    @Test
    void newUserGetsEmployeeGrantEvenWhenRequestedRoleAndJobTitleAreAdmin() {
        User operator = User.builder().id(1L).build();
        User newUser = User.builder()
                .fullName("Nguyen Van Minh")
                .email("minh.nguyen@congty.com")
                .role(UserRole.ADMIN.value())
                .departmentEntity(com.attendance.module.auth.model.Department.builder().id(40L).build())
                .jobTitleEntity(JobTitle.builder().id(36L).build())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(jobTitleRepository.findById(36L)).thenReturn(Optional.of(
                JobTitle.builder().id(36L).defaultRole(UserRole.ADMIN.value()).build()));
        when(departmentRepository.findById(40L)).thenReturn(Optional.of(
                com.attendance.module.auth.model.Department.builder().id(40L).departmentName("IT").domain("TECH").build()));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class)))
                .thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1303L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(5L).roleCode(UserRole.EMPLOYEE.value()).build()));

        controller.createUser(newUser, request);

        assertEquals(UserRole.EMPLOYEE.value(), newUser.getRole());
        verify(rbacService).assignRolesToUser(eq(1L), eq(1303L), eq(Set.of(5L)), eq(operator));
    }

    @Test
    void directorTitleDoesNotBypassDepartmentDomainRequirement() {
        User operator = User.builder().id(1L).build();
        User newDirector = User.builder()
                .fullName("Trần Giám Đốc")
                .email("giamdoc.tran@congty.com")
                .jobTitleEntity(JobTitle.builder().id(1L).titleCode("DIRECTOR").titleName("Giám đốc").defaultRole(UserRole.EXECUTIVE.value()).build())
                .employmentStatus(com.attendance.enums.EmploymentStatus.ACTIVE)
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(jobTitleRepository.findById(1L)).thenReturn(Optional.of(
                JobTitle.builder().id(1L).titleCode("DIRECTOR").titleName("Giám đốc").defaultRole(UserRole.EXECUTIVE.value()).build()));
        var exception = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.createUser(newDirector, request));
        assertEquals(com.attendance.enums.ErrorCode.VALIDATION_FAILED, exception.getErrorCode());
    }

    @Test
    void standardStaffWithoutDepartmentThrowsValidationException() {
        User operator = User.builder().id(1L).build();
        User staff = User.builder()
                .fullName("Lê Nhân Viên")
                .email("nhanvien.le@congty.com")
                .jobTitleEntity(JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(jobTitleRepository.findById(8L)).thenReturn(Optional.of(
                JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build()));

        com.attendance.exception.AppException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.createUser(staff, request)
        );

        org.junit.jupiter.api.Assertions.assertEquals(com.attendance.enums.ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("domain hợp lệ"));
    }

    @Test
    void standardStaffWithMismatchedBranchDepartmentThrowsValidationException() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder().id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Branch branchTsc = com.attendance.module.auth.model.Branch.builder().id(1L).branchName("Trụ sở chính").build();
        com.attendance.module.auth.model.Department deptHn = com.attendance.module.auth.model.Department.builder().id(12L).departmentName("Phòng Vận hành").domain("BUSINESS").branch(branchHn).build();

        User staff = User.builder()
                .fullName("Lê Nhân Viên")
                .email("nhanvien.le@congty.com")
                .branch(branchTsc)
                .departmentEntity(deptHn)
                .jobTitleEntity(JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(1L)).thenReturn(Optional.of(branchTsc));
        when(jobTitleRepository.findById(8L)).thenReturn(Optional.of(
                JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build()));
        when(departmentRepository.findById(12L)).thenReturn(Optional.of(deptHn));

        com.attendance.exception.AppException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.createUser(staff, request)
        );

        org.junit.jupiter.api.Assertions.assertEquals(com.attendance.enums.ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("không thuộc chi nhánh làm việc"));
    }

    @Test
    void standardStaffWithValidDepartmentSetsDepartmentStringAndCorrectPrefix() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder().id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptOps = com.attendance.module.auth.model.Department.builder().id(12L).departmentName("Phòng Vận hành & Kinh doanh").domain("BUSINESS").branch(branchHn).build();

        User staff = User.builder()
                .fullName("Lê Vận Hành")
                .email("vanhanh.le@congty.com")
                .branch(branchHn)
                .departmentEntity(deptOps)
                .jobTitleEntity(JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(4L)).thenReturn(Optional.of(branchHn));
        when(jobTitleRepository.findById(8L)).thenReturn(Optional.of(
                JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build()));
        when(departmentRepository.findById(12L)).thenReturn(Optional.of(deptOps));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class))).thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(3001L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(3L).roleCode(UserRole.EMPLOYEE.value()).build()));

        var response = controller.createUser(staff, request);

        assertEquals(200, response.getStatusCode().value());
        org.junit.jupiter.api.Assertions.assertEquals("Phòng Vận hành & Kinh doanh", staff.getDepartment());
        org.junit.jupiter.api.Assertions.assertTrue(staff.getEmployeeCode().startsWith("VH"));
        assertEquals(UserRole.EMPLOYEE.value(), staff.getRole());
        verify(rbacService).assignRolesToUser(eq(1L), eq(3001L), eq(Set.of(3L)), eq(operator));
    }

    @Test
    void createUserFallsBackToStaffRoleWhenEmployeeRoleIsAbsent() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder()
                .id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptHr = com.attendance.module.auth.model.Department.builder()
                .id(3L).departmentName("Phòng Nhân sự").domain("HR").branch(branchHn).build();
        User staff = User.builder()
                .fullName("Lê Thu Hà")
                .email("ha.le@congty.com")
                .branch(branchHn)
                .departmentEntity(deptHr)
                .jobTitleEntity(JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF")
                        .titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(4L)).thenReturn(Optional.of(branchHn));
        when(jobTitleRepository.findById(8L)).thenReturn(Optional.of(
                JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên").build()));
        when(departmentRepository.findById(3L)).thenReturn(Optional.of(deptHr));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class))).thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(3009L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value())).thenReturn(Optional.empty());
        when(systemRoleRepository.findByRoleCode(UserRole.STAFF.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(4L).roleCode(UserRole.STAFF.value()).build()));

        var response = controller.createUser(staff, request);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(UserRole.STAFF.value(), staff.getRole());
        verify(rbacService).assignRolesToUser(eq(1L), eq(3009L), eq(Set.of(4L)), eq(operator));
    }

    @Test
    void createUserAccepts512DimArcFaceEncodingByDefault() {
        User staff = buildValidStaffWithAvatar("arcface.512@congty.com");
        stubValidStaffCreation(3002L);
        when(faceAiClient.extractFaceBase64(anyString()))
                .thenReturn(Map.of("face_encoding", Collections.nCopies(512, 0.125)));
        when(fileStorageService.saveSnapshot(anyString(), eq("avatar"), anyLong()))
                .thenReturn("/uploads/avatar/512.jpg");

        var response = controller.createUser(staff, request);

        assertEquals(200, response.getStatusCode().value());
        org.junit.jupiter.api.Assertions.assertNotNull(staff.getFaceEncoding());
        assertEquals("/uploads/avatar/512.jpg", staff.getAvatarPath());
    }

    @Test
    void createUserRejects128DimLegacyEncoding() {
        User staff = buildValidStaffWithAvatar("dlib.128@congty.com");
        stubValidStaffCreation(null);
        when(faceAiClient.extractFaceBase64(anyString()))
                .thenReturn(Map.of("face_encoding", Collections.nCopies(128, 0.25)));

        var rejected128 = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.createUser(staff, request));
        assertEquals(com.attendance.enums.ErrorCode.VALIDATION_FAILED, rejected128.getErrorCode());
    }

    @Test
    void createUserRejectsUnexpectedFaceDimension() {
        User staff = buildValidStaffWithAvatar("bad.dim@congty.com");
        stubValidStaffCreation(null);
        when(faceAiClient.extractFaceBase64(anyString()))
                .thenReturn(Map.of("face_encoding", Collections.nCopies(64, 0.1)));

        var rejected = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.createUser(staff, request));
        assertEquals(com.attendance.enums.ErrorCode.VALIDATION_FAILED, rejected.getErrorCode());
    }

    private User buildValidStaffWithAvatar(String email) {
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder()
                .id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptOps = com.attendance.module.auth.model.Department.builder()
                .id(12L).departmentName("Phòng Vận hành").domain("BUSINESS").branch(branchHn).build();
        return User.builder()
                .fullName("Nhân Sự Ảnh")
                .email(email)
                .avatarBase64("data:image/jpeg;base64,/9j/4AAQ")
                .branch(branchHn)
                .departmentEntity(deptOps)
                .jobTitleEntity(JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF")
                        .titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build())
                .build();
    }

    private void stubValidStaffCreation(Long savedUserId) {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder()
                .id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptOps = com.attendance.module.auth.model.Department.builder()
                .id(12L).departmentName("Phòng Vận hành").domain("BUSINESS").branch(branchHn).build();
        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(4L)).thenReturn(Optional.of(branchHn));
        when(jobTitleRepository.findById(8L)).thenReturn(Optional.of(
                JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên")
                        .defaultRole(UserRole.EMPLOYEE.value()).build()));
        when(departmentRepository.findById(12L)).thenReturn(Optional.of(deptOps));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        if (savedUserId != null) {
            when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class)))
                    .thenReturn("reset-token");
            when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
                User saved = invocation.getArgument(0);
                saved.setId(savedUserId);
                return saved;
            });
            when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                    .thenReturn(Optional.of(SystemRole.builder().id(3L).roleCode(UserRole.EMPLOYEE.value()).build()));
        }
    }

    @Test
    void createUserAutoCreatesJobTitleWhenFreeformTitleNotFound() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder()
                .id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptTech = com.attendance.module.auth.model.Department.builder()
                .id(40L).departmentName("Kỹ thuật").domain("TECH").branch(branchHn).build();
        User newUser = User.builder()
                .fullName("Nguyễn Văn Hùng")
                .email("hung.nguyen@congty.com")
                .branch(branchHn)
                .departmentEntity(deptTech)
                .jobTitle("Senior Backend Java")
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(4L)).thenReturn(Optional.of(branchHn));
        when(departmentRepository.findById(40L)).thenReturn(Optional.of(deptTech));
        when(jobTitleRepository.findFirstByTitleNameIgnoreCase("Senior Backend Java")).thenReturn(Optional.empty());
        when(jobTitleRepository.findByTitleCode("SENIOR BACKEND JAVA")).thenReturn(Optional.empty());
        when(jobTitleRepository.existsByTitleCode("SENIOR_BACKEND_JAVA")).thenReturn(false);
        when(jobTitleRepository.save(any(JobTitle.class))).thenAnswer(invocation -> {
            JobTitle jt = invocation.getArgument(0);
            jt.setId(99L);
            return jt;
        });
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class))).thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1501L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(5L).roleCode(UserRole.EMPLOYEE.value()).build()));

        controller.createUser(newUser, request);

        assertEquals(99L, newUser.getJobTitleId());
        assertEquals("SENIOR_BACKEND_JAVA", newUser.getJobTitleEntity().getTitleCode());
        assertEquals("Senior Backend Java", newUser.getJobTitle());
        verify(jobTitleRepository).save(any(JobTitle.class));
    }

    @Test
    void createUserReusesExistingJobTitleByNameIgnoreCase() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder()
                .id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptOps = com.attendance.module.auth.model.Department.builder()
                .id(12L).departmentName("Phòng Vận hành").domain("BUSINESS").branch(branchHn).build();
        JobTitle existing = JobTitle.builder().id(83L).titleCode("OFFICIAL_STAFF")
                .titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build();
        User newUser = User.builder()
                .fullName("Lê Thị Hoa")
                .email("hoa.le@congty.com")
                .branch(branchHn)
                .departmentEntity(deptOps)
                .jobTitle("nhân viên")
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(4L)).thenReturn(Optional.of(branchHn));
        when(departmentRepository.findById(12L)).thenReturn(Optional.of(deptOps));
        when(jobTitleRepository.findFirstByTitleNameIgnoreCase("nhân viên")).thenReturn(Optional.of(existing));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class))).thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1502L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(5L).roleCode(UserRole.EMPLOYEE.value()).build()));

        controller.createUser(newUser, request);

        assertEquals(83L, newUser.getJobTitleId());
        assertEquals("Nhân viên", newUser.getJobTitle());
        verify(jobTitleRepository, org.mockito.Mockito.never()).save(any(JobTitle.class));
    }

    @Test
    void createUserRecordsInitialActiveSalaryWhenProvided() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder()
                .id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptOps = com.attendance.module.auth.model.Department.builder()
                .id(12L).departmentName("Phòng Vận hành").domain("BUSINESS").branch(branchHn).build();
        java.time.LocalDate start = java.time.LocalDate.of(2026, 12, 8);
        java.math.BigDecimal initialSalary = new java.math.BigDecimal("15000000");
        User newUser = User.builder()
                .fullName("Phạm Văn An")
                .email("an.pham@congty.com")
                .branch(branchHn)
                .departmentEntity(deptOps)
                .jobTitleEntity(JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF")
                        .titleName("Nhân viên").defaultRole(UserRole.EMPLOYEE.value()).build())
                .startDate(start)
                .initialBaseSalary(initialSalary)
                .salaryDecisionReference("HDLD-2026-088")
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(4L)).thenReturn(Optional.of(branchHn));
        when(jobTitleRepository.findById(8L)).thenReturn(Optional.of(
                JobTitle.builder().id(8L).titleCode("OFFICIAL_STAFF").titleName("Nhân viên")
                        .defaultRole(UserRole.EMPLOYEE.value()).build()));
        when(departmentRepository.findById(12L)).thenReturn(Optional.of(deptOps));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class))).thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1503L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.EMPLOYEE.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(5L).roleCode(UserRole.EMPLOYEE.value()).build()));

        controller.createUser(newUser, request);

        verify(compensationAdministrationService).recordAssignment(newUser, operator, start);
        verify(compensationAdministrationService).recordInitialSalary(
                newUser, initialSalary, start, "HDLD-2026-088", operator);
    }

    @Test
    void createUserAssignsInternRoleWhenEmploymentStatusIsIntern() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder()
                .id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Department deptTech = com.attendance.module.auth.model.Department.builder()
                .id(40L).departmentName("Kỹ thuật").domain("TECH").branch(branchHn).build();
        User intern = User.builder()
                .fullName("Nguyễn Thực Tập")
                .email("intern.nguyen@congty.com")
                .branch(branchHn)
                .departmentEntity(deptTech)
                .employmentStatus(com.attendance.enums.EmploymentStatus.INTERN)
                .jobTitleEntity(JobTitle.builder().id(87L).titleCode("INTERN")
                        .titleName("Thực tập sinh").defaultRole(UserRole.INTERN.value()).build())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(branchRepository.findById(4L)).thenReturn(Optional.of(branchHn));
        when(jobTitleRepository.findById(87L)).thenReturn(Optional.of(
                JobTitle.builder().id(87L).titleCode("INTERN").titleName("Thực tập sinh")
                        .defaultRole(UserRole.INTERN.value()).build()));
        when(departmentRepository.findById(40L)).thenReturn(Optional.of(deptTech));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class))).thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1504L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.INTERN.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(12L).roleCode(UserRole.INTERN.value()).build()));

        var response = controller.createUser(intern, request);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(UserRole.INTERN.value(), intern.getRole());
        verify(rbacService).assignRolesToUser(eq(1L), eq(1504L), eq(Set.of(12L)), eq(operator));
    }

    @Test
    void updateUserFaceEnrollsArcFace512AndSavesAvatar() {
        User operator = User.builder().id(1L).build();
        User target = User.builder().id(1601L).fullName("Nhân viên A").email("a@demo.local").build();
        java.util.List<Double> vector512 = java.util.Collections.nCopies(512, 0.1d);

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(userRepository.findById(1601L)).thenReturn(Optional.of(target));
        when(dataScopeService.canAccessUser(1601L, "face:manage")).thenReturn(true);
        when(faceAiClient.extractFaceBase64("data:image/jpeg;base64,abc"))
                .thenReturn(Map.of("face_encoding", vector512));
        when(fileStorageService.saveSnapshot(eq("data:image/jpeg;base64,abc"), eq("avatar"), anyLong()))
                .thenReturn("/uploads/avatar_1601.jpg");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(dataScopeService.createResourceContext(target)).thenReturn(null);
        when(dataScopeService.authorize("user:read", null)).thenReturn(true);

        var response = controller.updateUserFace(1601L, Map.of("avatarBase64", "data:image/jpeg;base64,abc"));

        assertEquals(200, response.getStatusCode().value());
        assertEquals("/uploads/avatar_1601.jpg", target.getAvatarPath());
        assertEquals(Boolean.TRUE, response.getBody().getData().getHasFaceEnrolled());
        verify(auditLogService).record(eq("UPDATE_USER_FACE"), eq("User"), eq(1601L), eq(operator), any(), any());
    }

    @Test
    void updateUserFaceRejectsWhenOutOfScope() {
        User operator = User.builder().id(1L).build();
        User target = User.builder().id(1602L).fullName("Nhân viên B").email("b@demo.local").build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(userRepository.findById(1602L)).thenReturn(Optional.of(target));
        when(dataScopeService.canAccessUser(1602L, "face:manage")).thenReturn(false);

        com.attendance.exception.AppException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.updateUserFace(1602L, Map.of("avatarBase64", "data:image/jpeg;base64,abc")));

        assertEquals(com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void updateUserFaceRejectsNon512Vector() {
        User operator = User.builder().id(1L).build();
        User target = User.builder().id(1603L).fullName("Nhân viên C").email("c@demo.local").build();
        java.util.List<Double> vector128 = java.util.Collections.nCopies(128, 0.1d);

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(userRepository.findById(1603L)).thenReturn(Optional.of(target));
        when(dataScopeService.canAccessUser(1603L, "face:manage")).thenReturn(true);
        when(faceAiClient.extractFaceBase64("data:image/jpeg;base64,abc"))
                .thenReturn(Map.of("face_encoding", vector128));

        com.attendance.exception.AppException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.updateUserFace(1603L, Map.of("avatarBase64", "data:image/jpeg;base64,abc")));

        assertEquals(com.attendance.enums.ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
    }

    @Test
    void updateUserSupportsAvatarBase64WithFaceManagePermissionAndRejectsWithoutIt() {
        User operator = User.builder().id(1L).build();
        User existing = User.builder().id(1604L).fullName("Nhân viên D").email("d@demo.local").build();
        User patch = User.builder().fullName("Nhân viên D Mới").avatarBase64("data:image/jpeg;base64,xyz").build();
        java.util.List<Double> vector512 = java.util.Collections.nCopies(512, 0.2d);

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(userRepository.findById(1604L)).thenReturn(Optional.of(existing));
        when(dataScopeService.canAccessUser(1604L, "user:update")).thenReturn(true);
        when(dataScopeService.canAccessUser(1604L, "face:manage")).thenReturn(true);
        when(faceAiClient.extractFaceBase64("data:image/jpeg;base64,xyz"))
                .thenReturn(Map.of("face_encoding", vector512));
        when(fileStorageService.saveSnapshot(eq("data:image/jpeg;base64,xyz"), eq("avatar"), anyLong()))
                .thenReturn("/uploads/avatar_1604.jpg");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(dataScopeService.createResourceContext(existing)).thenReturn(null);
        when(dataScopeService.authorize("user:read", null)).thenReturn(true);
        when(dataScopeService.authorize("user:read_bank_details", null)).thenReturn(false);

        var response = controller.updateUser(1604L, patch);
        assertEquals(200, response.getStatusCode().value());
        assertEquals("/uploads/avatar_1604.jpg", existing.getAvatarPath());
        assertEquals(Boolean.TRUE, response.getBody().getData().getHasFaceEnrolled());

        when(dataScopeService.canAccessUser(1604L, "face:manage")).thenReturn(false);
        com.attendance.exception.AppException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.updateUser(1604L, patch));
        assertEquals(com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void updateUserFaceThrowsFileStorageErrorWhenSnapshotSaveReturnsNull() {
        User operator = User.builder().id(1L).build();
        User target = User.builder()
                .id(1605L)
                .fullName("Nhân viên E")
                .email("e@demo.local")
                .avatarPath("/uploads/old.jpg")
                .build();
        java.util.List<Double> vector512 = java.util.Collections.nCopies(512, 0.3d);

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(userRepository.findById(1605L)).thenReturn(Optional.of(target));
        when(dataScopeService.canAccessUser(1605L, "face:manage")).thenReturn(true);
        when(faceAiClient.extractFaceBase64("data:image/jpeg;base64,abc"))
                .thenReturn(Map.of("face_encoding", vector512));
        when(fileStorageService.saveSnapshot("data:image/jpeg;base64,abc", "avatar", 1605L))
                .thenReturn(null);

        com.attendance.exception.AppException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.updateUserFace(1605L, Map.of("avatarBase64", "data:image/jpeg;base64,abc")));

        assertEquals(com.attendance.enums.ErrorCode.FILE_STORAGE_ERROR, ex.getErrorCode());
        assertEquals("/uploads/old.jpg", target.getAvatarPath());
    }

    @Test
    void extractFacePropagatesSpecificAppExceptionFromAiClient() throws Exception {
        org.springframework.mock.web.MockMultipartFile file = new org.springframework.mock.web.MockMultipartFile(
                "image", "face.jpg", "image/jpeg", new byte[]{1, 2, 3});
        when(faceAiClient.extractFace(file))
                .thenThrow(new com.attendance.exception.AppException(
                        com.attendance.enums.ErrorCode.FACE_NOT_DETECTED, "Không nhận diện được khuôn mặt trong ảnh."));

        com.attendance.exception.AppException ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.attendance.exception.AppException.class,
                () -> controller.extractFace(file));

        assertEquals(com.attendance.enums.ErrorCode.FACE_NOT_DETECTED, ex.getErrorCode());
    }
}
