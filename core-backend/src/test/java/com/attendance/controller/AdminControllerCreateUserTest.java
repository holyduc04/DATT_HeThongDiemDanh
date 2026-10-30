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
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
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
    @Mock private HttpServletRequest request;

    @Test
    void newUserGetsEmployeeGrantEvenWhenRequestedRoleAndJobTitleAreAdmin() {
        User operator = User.builder().id(1L).build();
        User newUser = User.builder()
                .fullName("Nguyen Van Minh")
                .email("minh.nguyen@congty.com")
                .role(UserRole.ADMIN.value())
                .jobTitleEntity(JobTitle.builder().id(36L).build())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(operator);
        when(jobTitleRepository.findById(36L)).thenReturn(Optional.of(
                JobTitle.builder().id(36L).defaultRole(UserRole.ADMIN.value()).build()));
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class)))
                .thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(1303L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.ADMIN.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(5L).build()));

        controller.createUser(newUser, request);

        assertEquals(UserRole.ADMIN.value(), newUser.getRole());
        verify(rbacService).assignRolesToUser(eq(1L), eq(1303L), eq(Set.of(5L)), eq(operator));
    }

    @Test
    void newDirectorUserAllowedWithNullDepartmentAndGetsGDCode() {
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
        when(passwordEncoder.encode("123456")).thenReturn("hashed-password");
        when(passwordResetTokenService.issueResetToken(any(User.class), any(Duration.class)))
                .thenReturn("reset-token");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(2001L);
            return saved;
        });
        when(systemRoleRepository.findByRoleCode(UserRole.EXECUTIVE.value()))
                .thenReturn(Optional.of(SystemRole.builder().id(2L).build()));

        var response = controller.createUser(newDirector, request);

        assertEquals(200, response.getStatusCode().value());
        org.junit.jupiter.api.Assertions.assertNull(newDirector.getDepartmentEntity());
        org.junit.jupiter.api.Assertions.assertNull(newDirector.getDepartment());
        org.junit.jupiter.api.Assertions.assertTrue(newDirector.getEmployeeCode().startsWith("GD"));
        assertEquals(UserRole.EXECUTIVE.value(), newDirector.getRole());
        verify(rbacService).assignRolesToUser(eq(1L), eq(2001L), eq(Set.of(2L)), eq(operator));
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
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("bắt buộc phải thuộc một phòng ban"));
    }

    @Test
    void standardStaffWithMismatchedBranchDepartmentThrowsValidationException() {
        User operator = User.builder().id(1L).build();
        com.attendance.module.auth.model.Branch branchHn = com.attendance.module.auth.model.Branch.builder().id(4L).branchName("Chi nhánh Hà Nội").build();
        com.attendance.module.auth.model.Branch branchTsc = com.attendance.module.auth.model.Branch.builder().id(1L).branchName("Trụ sở chính").build();
        com.attendance.module.auth.model.Department deptHn = com.attendance.module.auth.model.Department.builder().id(12L).departmentName("Phòng Vận hành").branch(branchHn).build();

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
        com.attendance.module.auth.model.Department deptOps = com.attendance.module.auth.model.Department.builder().id(12L).departmentName("Phòng Vận hành & Kinh doanh").branch(branchHn).build();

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
                .thenReturn(Optional.of(SystemRole.builder().id(3L).build()));

        var response = controller.createUser(staff, request);

        assertEquals(200, response.getStatusCode().value());
        org.junit.jupiter.api.Assertions.assertEquals("Phòng Vận hành & Kinh doanh", staff.getDepartment());
        org.junit.jupiter.api.Assertions.assertTrue(staff.getEmployeeCode().startsWith("VH"));
        assertEquals(UserRole.EMPLOYEE.value(), staff.getRole());
        verify(rbacService).assignRolesToUser(eq(1L), eq(3001L), eq(Set.of(3L)), eq(operator));
    }
}
