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
}
