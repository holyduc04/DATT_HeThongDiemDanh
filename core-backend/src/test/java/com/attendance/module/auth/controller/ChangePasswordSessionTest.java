package com.attendance.module.auth.controller;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.PasswordResetTokenService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.system.service.AppUrlService;
import com.attendance.module.system.service.EmailService;
import com.attendance.security.JwtAuthenticationFilter;
import com.attendance.security.JwtUtils;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChangePasswordSessionTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-at-least-32-bytes-long-1234";

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private AuthenticatedUserService authenticatedUserService;
    @Mock private PasswordResetTokenService passwordResetTokenService;
    @Mock private EmailService emailService;
    @Mock private AppUrlService appUrlService;
    @Mock private RbacService rbacService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void changePassword_ReissuesFreshJwtWithMustChangePasswordFalse() {
        JwtUtils jwtUtils = new JwtUtils(TEST_SECRET, 86400000L);
        AuthController controller = new AuthController(
                userRepository,
                passwordEncoder,
                jwtUtils,
                authenticatedUserService,
                passwordResetTokenService,
                emailService,
                appUrlService,
                rbacService
        );

        User user = User.builder()
                .id(1305L)
                .email("ha.le@demo.local")
                .fullName("Lê Thu Hà")
                .employeeCode("HR-001")
                .role("ROLE_EMPLOYEE")
                .status(AccountStatus.ACTIVE)
                .password("encoded-old")
                .mustChangePassword(true)
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(user);
        when(passwordEncoder.matches("123456", "encoded-old")).thenReturn(true);
        when(passwordEncoder.matches("NewPass123", "encoded-old")).thenReturn(false);
        when(passwordEncoder.encode("NewPass123")).thenReturn("encoded-new");
        when(rbacService.getRoleCodesForUser(user)).thenReturn(Set.of("ROLE_EMPLOYEE"));
        when(rbacService.getPermissionsForUser(user)).thenReturn(Set.of("attendance:checkin", "user:onboard"));

        var resp = controller.changePassword(Map.of(
                "currentPassword", "123456",
                "newPassword", "NewPass123",
                "confirmPassword", "NewPass123"
        ));

        assertEquals(200, resp.getStatusCode().value());
        assertNotNull(resp.getBody());
        assertTrue(resp.getBody().isSuccess());
        Map<String, Object> data = resp.getBody().getData();
        assertNotNull(data);
        String newToken = (String) data.get("token");
        assertNotNull(newToken);
        assertFalse(Boolean.TRUE.equals(data.get("mustChangePassword")));
        assertEquals(Boolean.FALSE, jwtUtils.getMustChangePasswordFromToken(newToken));
        assertEquals(Set.of("ROLE_EMPLOYEE"), data.get("roles"));
        assertEquals(Set.of("attendance:checkin", "user:onboard"), data.get("permissions"));
        verify(userRepository).save(user);
    }

    @Test
    void jwtFilter_AllowsApiRequestAfterDbClearsMustChangePasswordEvenWithOldJwt() throws Exception {
        JwtUtils jwtUtils = new JwtUtils(TEST_SECRET, 86400000L);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtUtils, userRepository);

        User tokenUser = User.builder()
                .id(1305L)
                .email("ha.le@demo.local")
                .role("ROLE_EMPLOYEE")
                .status(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .build();
        String staleJwt = jwtUtils.generateToken(tokenUser, Set.of("ROLE_EMPLOYEE"), Set.of("attendance:checkin"));

        User dbUser = User.builder()
                .id(1305L)
                .email("ha.le@demo.local")
                .role("ROLE_EMPLOYEE")
                .status(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .build();
        when(userRepository.findById(1305L)).thenReturn(Optional.of(dbUser));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/attendance/today");
        req.addHeader("Authorization", "Bearer " + staleJwt);
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(req, res);
        assertEquals(200, res.getStatus());
        User principal = (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        assertFalse(Boolean.TRUE.equals(principal.getMustChangePassword()));
    }

    @Test
    void jwtFilter_BlocksApiRequestWhenDbStillRequiresPasswordChange() throws Exception {
        JwtUtils jwtUtils = new JwtUtils(TEST_SECRET, 86400000L);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtUtils, userRepository);

        User dbUser = User.builder()
                .id(1305L)
                .email("ha.le@demo.local")
                .role("ROLE_EMPLOYEE")
                .status(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .build();
        String jwt = jwtUtils.generateToken(dbUser, Set.of("ROLE_EMPLOYEE"), Set.of("attendance:checkin"));
        when(userRepository.findById(1305L)).thenReturn(Optional.of(dbUser));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/attendance/today");
        req.addHeader("Authorization", "Bearer " + jwt);
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        verify(chain, never()).doFilter(any(), any());
        assertEquals(403, res.getStatus());
        assertTrue(res.getContentAsString().contains("AUTH_006"));
    }
}
