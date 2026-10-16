package com.attendance.service;

import com.attendance.dto.CreateTenantRequestDTO;
import com.attendance.dto.TenantResponseDTO;
import com.attendance.enums.AccountStatus;
import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.model.*;
import com.attendance.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TenantManagementServiceTest {

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SystemRoleRepository systemRoleRepository;

    @Mock
    private PermissionRepository permissionRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private TenantManagementService tenantManagementService;

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private BranchRepository branchRepository;

    private DataScopeService dataScopeService;
    private RbacService rbacService;

    private User superAdminUser;

    @BeforeEach
    void setUp() {
        dataScopeService = new DataScopeService(
                authenticatedUserService,
                userRepository,
                departmentRepository,
                branchRepository
        );

        rbacService = new RbacService(
                permissionRepository,
                systemRoleRepository,
                null,
                userRepository,
                auditLogService
        );

        superAdminUser = User.builder()
                .id(999L)
                .email("superadmin@platform.local")
                .fullName("Platform Super Admin")
                .role(UserRole.SUPER_ADMIN.value())
                .tenantId(null)
                .status(AccountStatus.ACTIVE)
                .build();
    }

    @Test
    @DisplayName("1. Super Admin tạo Tenant mới và tự động sinh Tenant Admin ban đầu")
    void testSuperAdminCreatesTenantAndGeneratesTenantAdmin_Success() {
        CreateTenantRequestDTO request = CreateTenantRequestDTO.builder()
                .tenantCode("ACME_CORP")
                .tenantName("Tập đoàn Acme Quốc tế")
                .adminEmail("admin@acme.com")
                .adminFullName("Nguyễn Văn Quản Trị")
                .adminPassword("AdminSecure@2026")
                .build();

        when(tenantRepository.existsByTenantCode("ACME_CORP")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("admin@acme.com")).thenReturn(Optional.empty());

        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> {
            Tenant t = invocation.getArgument(0);
            t.setId(10L);
            return t;
        });

        when(permissionRepository.findByCodeIn(anySet())).thenReturn(List.of(
                Permission.builder().code("user:read").name("Xem user").build(),
                Permission.builder().code("role:manage").name("Quản lý role").build()
        ));

        when(systemRoleRepository.save(any(SystemRole.class))).thenAnswer(invocation -> {
            SystemRole r = invocation.getArgument(0);
            r.setId(100L);
            return r;
        });

        when(passwordEncoder.encode("AdminSecure@2026")).thenReturn("$2a$10$encodedMockPassword");
        when(userRepository.existsByEmployeeCode(anyString())).thenReturn(false);

        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(50L);
            return u;
        });

        TenantResponseDTO response = tenantManagementService.createTenant(request, superAdminUser);

        assertNotNull(response);
        assertEquals(10L, response.getId());
        assertEquals("ACME_CORP", response.getTenantCode());
        assertEquals("Tập đoàn Acme Quốc tế", response.getTenantName());
        assertEquals("ACTIVE", response.getStatus());
        assertEquals("admin@acme.com", response.getAdminEmail());
        assertEquals("Nguyễn Văn Quản Trị", response.getAdminFullName());

        verify(tenantRepository, times(1)).save(any(Tenant.class));
        verify(userRepository, times(1)).save(argThat(user ->
                user.getTenantId().equals(10L) &&
                user.getRole().equals(UserRole.ADMIN.value()) &&
                user.getEmail().equals("admin@acme.com") &&
                user.getStatus() == AccountStatus.ACTIVE &&
                Boolean.TRUE.equals(user.getMustChangePassword())
        ));
        verify(auditLogService, times(1)).record(eq("CREATE_TENANT"), eq("Tenant"), eq(10L), eq(superAdminUser), isNull(), eq("ACME_CORP"));
        verify(auditLogService, times(1)).record(eq("ASSIGN_TENANT_ADMIN"), eq("User"), eq(50L), eq(superAdminUser), isNull(), eq("admin@acme.com"));
    }

    @Test
    @DisplayName("2. Chặn tạo Tenant khi mã Tenant đã tồn tại")
    void testCreateTenant_DuplicateTenantCode_ThrowsException() {
        CreateTenantRequestDTO request = CreateTenantRequestDTO.builder()
                .tenantCode("EXISTING_CODE")
                .tenantName("Doanh nghiệp Đã tồn tại")
                .adminEmail("admin@exist.com")
                .adminFullName("Admin Exist")
                .build();

        when(tenantRepository.existsByTenantCode("EXISTING_CODE")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () ->
                tenantManagementService.createTenant(request, superAdminUser));

        assertTrue(ex.getMessage().contains("Mã doanh nghiệp đã tồn tại"));
        verify(tenantRepository, never()).save(any(Tenant.class));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("3. Chặn tạo Tenant khi Email Admin đã tồn tại trên hệ thống")
    void testCreateTenant_DuplicateAdminEmail_ThrowsException() {
        CreateTenantRequestDTO request = CreateTenantRequestDTO.builder()
                .tenantCode("NEW_CORP")
                .tenantName("Doanh nghiệp Mới")
                .adminEmail("existing.admin@platform.com")
                .adminFullName("Admin New")
                .build();

        when(tenantRepository.existsByTenantCode("NEW_CORP")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("existing.admin@platform.com"))
                .thenReturn(Optional.of(User.builder().id(12L).email("existing.admin@platform.com").build()));

        AppException ex = assertThrows(AppException.class, () ->
                tenantManagementService.createTenant(request, superAdminUser));

        assertTrue(ex.getMessage().contains("Email quản trị viên đã tồn tại"));
        verify(tenantRepository, never()).save(any(Tenant.class));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("4. Cập nhật trạng thái Tenant (Khóa / Kích hoạt doanh nghiệp)")
    void testUpdateTenantStatus_Success() {
        Tenant tenant = new Tenant();
        tenant.setId(5L);
        tenant.setTenantCode("CORP_5");
        tenant.setTenantName("Doanh nghiệp 5");
        tenant.setStatus(com.attendance.enums.TenantStatus.ACTIVE);

        when(tenantRepository.findById(5L)).thenReturn(Optional.of(tenant));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TenantResponseDTO response = tenantManagementService.updateTenantStatus(5L, "LOCKED", superAdminUser);

        assertNotNull(response);
        assertEquals("LOCKED", response.getStatus());
        verify(tenantRepository, times(1)).save(tenant);
        verify(auditLogService, times(1)).record("UPDATE_TENANT_STATUS", "Tenant", 5L, superAdminUser, "ACTIVE", "LOCKED");
    }

    @Test
    @DisplayName("5. Super Admin bị chặn truy cập dữ liệu nhân sự nội bộ (visibleUserIds ném AccessDeniedException)")
    void testSuperAdminDataScope_ThrowsAccessDeniedOnTenantInternalData() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(superAdminUser);

        AccessDeniedException ex = assertThrows(AccessDeniedException.class, () ->
                dataScopeService.visibleUserIds());

        assertTrue(ex.getMessage().contains("Super Admin không có quyền truy cập dữ liệu nhân sự nội bộ của tenant"));
    }

    @Test
    @DisplayName("6. Super Admin gọi currentTenantId() trả về null không throw IllegalStateException")
    void testSuperAdminCurrentTenantId_ReturnsNullWithoutException() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(superAdminUser);

        Long tenantId = dataScopeService.currentTenantId();
        assertNull(tenantId);
    }

    @Test
    @DisplayName("7. Super Admin quản lý được Tenant Admin nhưng không được xem trộm nhân viên tiêu chuẩn")
    void testSuperAdminCanAccessUser_AllowsTenantAdmin_DeniesRegularEmployee() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(superAdminUser);

        User tenantAdmin = User.builder()
                .id(101L)
                .tenantId(10L)
                .role(UserRole.ADMIN.value())
                .build();

        User employee = User.builder()
                .id(102L)
                .tenantId(10L)
                .role(UserRole.EMPLOYEE.value())
                .build();

        when(userRepository.findById(101L)).thenReturn(Optional.of(tenantAdmin));
        when(userRepository.findById(102L)).thenReturn(Optional.of(employee));

        // Super Admin quản lý được Tenant Admin
        assertTrue(dataScopeService.canAccessUser(101L));

        // Super Admin KHÔNG có quyền truy cập nhân viên nghiệp vụ nội bộ
        assertFalse(dataScopeService.canAccessUser(102L));
    }

    @Test
    @DisplayName("8. ROLE_SUPER_ADMIN tuyệt đối không có quyền nghiệp vụ nội bộ (bảng lương, chấm công, nghỉ phép)")
    void testSuperAdminPermissionsMatrix_NoInternalBusinessPermissions() {
        Set<String> superAdminPermissions = rbacService.getPermissionsForUser(superAdminUser);

        // Quyền platform phải có
        assertTrue(superAdminPermissions.contains("tenant:create"));
        assertTrue(superAdminPermissions.contains("tenant:read_all"));
        assertTrue(superAdminPermissions.contains("tenant:update"));
        assertTrue(superAdminPermissions.contains("tenant:update_status"));
        assertTrue(superAdminPermissions.contains("tenant:assign_admin"));
        assertTrue(superAdminPermissions.contains("audit:read"));
        assertTrue(superAdminPermissions.contains("system:config"));

        // Quyền nghiệp vụ nội bộ doanh nghiệp PHẢI KHÔNG CÓ
        assertFalse(superAdminPermissions.contains("payroll:read_own"));
        assertFalse(superAdminPermissions.contains("payroll:read_all"));
        assertFalse(superAdminPermissions.contains("payroll:calculate"));
        assertFalse(superAdminPermissions.contains("payroll:approve"));
        assertFalse(superAdminPermissions.contains("payroll:lock"));
        assertFalse(superAdminPermissions.contains("attendance:read_all"));
        assertFalse(superAdminPermissions.contains("leave:read_all"));
    }
}
