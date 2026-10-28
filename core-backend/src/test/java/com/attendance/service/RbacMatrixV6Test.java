package com.attendance.service;

import com.attendance.module.auth.service.RbacService;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.PermissionGrant;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.AuthorizationScopeRepository;
import com.attendance.module.auth.repository.AuthoritySourceRepository;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.auth.repository.PermissionGrantRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.repository.RolePermissionScopeTypeRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RbacMatrixV6Test {

    @Mock private PermissionRepository permissionRepository;
    @Mock private SystemRoleRepository systemRoleRepository;
    @Mock private JobTitleRepository jobTitleRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private PermissionGrantRepository permissionGrantRepository;
    @Mock private AuthorizationScopeRepository authorizationScopeRepository;
    @Mock private AuthoritySourceRepository authoritySourceRepository;
    @Mock private RolePermissionScopeTypeRepository rolePermissionScopeTypeRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private BranchRepository branchRepository;

    @InjectMocks private RbacService rbacService;

    @Test
    @DisplayName("Quyền đăng nhập chỉ được lấy từ permission grant đang hiệu lực")
    void permissionsComeOnlyFromActiveGrants() {
        User user = User.builder().id(101L).role("ROLE_ADMIN").build();
        Permission readUser = Permission.builder().id(1L).code("user:read").build();
        Permission readOwn = Permission.builder().id(2L).code("payroll:read_own").build();

        when(permissionGrantRepository.findActiveGrantsForSubject(eq(101L), any(LocalDateTime.class)))
                .thenReturn(List.of(
                        PermissionGrant.builder().permission(readUser).build(),
                        PermissionGrant.builder().permission(readOwn).build()));

        assertEquals(Set.of("user:read", "payroll:read_own"), rbacService.getPermissionsForUser(user));
    }

    @Test
    @DisplayName("Role legacy hoặc job title không tự cấp quyền khi không có grant")
    void legacyRoleAndJobTitleDoNotGrantPermissions() {
        User user = User.builder().id(101L).role("ROLE_EXECUTIVE").build();
        when(permissionGrantRepository.findActiveGrantsForSubject(eq(101L), any(LocalDateTime.class)))
                .thenReturn(List.of());

        assertEquals(Set.of(), rbacService.getPermissionsForUser(user));
    }
}
