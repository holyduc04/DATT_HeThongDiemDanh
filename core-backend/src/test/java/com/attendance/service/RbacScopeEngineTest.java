package com.attendance.service;

import com.attendance.model.AuthorizationScope;
import com.attendance.model.Permission;
import com.attendance.model.PermissionGrant;
import com.attendance.model.User;
import com.attendance.repository.*;
import com.attendance.security.ResourceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RbacScopeEngineTest {

    @Mock
    private PermissionRepository permissionRepository;

    @Mock
    private SystemRoleRepository systemRoleRepository;

    @Mock
    private JobTitleRepository jobTitleRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private PermissionGrantRepository permissionGrantRepository;

    @Mock
    private AuthorizationScopeRepository authorizationScopeRepository;

    @Mock
    private AuthoritySourceRepository authoritySourceRepository;

    @Mock
    private RolePermissionScopeTypeRepository rolePermissionScopeTypeRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private BranchRepository branchRepository;

    @InjectMocks
    private RbacService rbacService;

    private User employeeUser;
    private User managerUser;
    private Permission readBankPerm;
    private Permission approveLeavePerm;

    @BeforeEach
    void setUp() {
        employeeUser = User.builder()
                .id(101L)
                .tenantId(1L)
                .role("ROLE_EMPLOYEE")
                .build();

        managerUser = User.builder()
                .id(202L)
                .tenantId(1L)
                .role("ROLE_LINE_MANAGER")
                .build();

        readBankPerm = Permission.builder()
                .id(1L)
                .code("user:read_bank_details")
                .name("Xem chi tiết tài khoản ngân hàng")
                .build();

        approveLeavePerm = Permission.builder()
                .id(2L)
                .code("leave:approve")
                .name("Phê duyệt đơn nghỉ phép")
                .build();
    }

    @Test
    @DisplayName("SCOPE_SELF: Nhân viên chỉ được xem thông tin nhạy cảm của chính mình")
    void testScopeSelf_AllowsSelf_RejectsOthers() {
        AuthorizationScope selfScope = AuthorizationScope.builder()
                .id(1L)
                .scopeType("SCOPE_SELF")
                .targetKey("SELF")
                .build();

        PermissionGrant selfGrant = PermissionGrant.builder()
                .id(1L)
                .tenantId(1L)
                .subjectId(101L)
                .permission(readBankPerm)
                .scope(selfScope)
                .build();

        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(101L), eq("user:read_bank_details"), any(LocalDateTime.class)))
                .thenReturn(List.of(selfGrant));

        // Tài nguyên thuộc chính mình
        ResourceContext ownResource = ResourceContext.builder()
                .tenantId(1L)
                .ownerUserId(101L)
                .build();

        // Tài nguyên của người khác (ID 102)
        ResourceContext otherResource = ResourceContext.builder()
                .tenantId(1L)
                .ownerUserId(102L)
                .build();

        assertTrue(rbacService.hasPermissionWithScope(101L, "user:read_bank_details", ownResource));
        assertFalse(rbacService.hasPermissionWithScope(101L, "user:read_bank_details", otherResource));
    }

    @Test
    @DisplayName("SCOPE_DEPT_DIRECT: Trưởng phòng chỉ được duyệt tài nguyên trong phòng trực tiếp")
    void testScopeDeptDirect_AllowsTargetDept_RejectsOtherDept() {
        AuthorizationScope deptScope = AuthorizationScope.builder()
                .id(2L)
                .scopeType("SCOPE_DEPT_DIRECT")
                .targetKey("DEPT:10")
                .departmentId(10L)
                .build();

        PermissionGrant deptGrant = PermissionGrant.builder()
                .id(2L)
                .tenantId(1L)
                .subjectId(202L)
                .permission(approveLeavePerm)
                .scope(deptScope)
                .build();

        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(202L), eq("leave:approve"), any(LocalDateTime.class)))
                .thenReturn(List.of(deptGrant));

        // Tài nguyên thuộc Department 10
        ResourceContext matchingDept = ResourceContext.builder()
                .tenantId(1L)
                .departmentId(10L)
                .build();

        // Tài nguyên thuộc Department 20
        ResourceContext otherDept = ResourceContext.builder()
                .tenantId(1L)
                .departmentId(20L)
                .build();

        assertTrue(rbacService.hasPermissionWithScope(202L, "leave:approve", matchingDept));
        assertFalse(rbacService.hasPermissionWithScope(202L, "leave:approve", otherDept));
    }

    @Test
    @DisplayName("SCOPE_TENANT: Phạm vi toàn doanh nghiệp bảo đảm cách ly liên Tenant")
    void testScopeTenant_AllowsSameTenant_RejectsDifferentTenant() {
        AuthorizationScope tenantScope = AuthorizationScope.builder()
                .id(3L)
                .scopeType("SCOPE_TENANT")
                .targetKey("TENANT:1")
                .build();

        PermissionGrant tenantGrant = PermissionGrant.builder()
                .id(3L)
                .tenantId(1L)
                .subjectId(202L)
                .permission(approveLeavePerm)
                .scope(tenantScope)
                .build();

        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(202L), eq("leave:approve"), any(LocalDateTime.class)))
                .thenReturn(List.of(tenantGrant));

        // Tài nguyên cùng tenant 1
        ResourceContext sameTenant = ResourceContext.builder()
                .tenantId(1L)
                .departmentId(99L)
                .build();

        // Tài nguyên tenant 2
        ResourceContext differentTenant = ResourceContext.builder()
                .tenantId(2L)
                .departmentId(99L)
                .build();

        assertTrue(rbacService.hasPermissionWithScope(202L, "leave:approve", sameTenant));
        assertFalse(rbacService.hasPermissionWithScope(202L, "leave:approve", differentTenant));
    }

    @Test
    @DisplayName("SCOPE_UNIT_TREE: Phạm vi cây đơn vị bao gồm phòng con thực tế")
    void testScopeUnitTree_AllowsDescendantDepartment() {
        AuthorizationScope treeScope = AuthorizationScope.builder()
                .id(4L)
                .scopeType("SCOPE_UNIT_TREE")
                .departmentId(10L)
                .targetKey("DEPARTMENT_TREE:10")
                .build();
        PermissionGrant treeGrant = PermissionGrant.builder()
                .tenantId(1L)
                .subjectId(202L)
                .permission(approveLeavePerm)
                .scope(treeScope)
                .build();
        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(202L), eq("leave:approve"), any(LocalDateTime.class)))
                .thenReturn(List.of(treeGrant));
        when(departmentRepository.findSubtreeIds(1L, List.of(10L))).thenReturn(List.of(10L, 11L));

        assertTrue(rbacService.hasPermissionWithScope(202L, "leave:approve",
                ResourceContext.builder().tenantId(1L).departmentId(11L).build()));
        assertFalse(rbacService.hasPermissionWithScope(202L, "leave:approve",
                ResourceContext.builder().tenantId(1L).departmentId(12L).build()));
    }

    @Test
    @DisplayName("Không có grant thì từ chối, không fallback sang role legacy")
    void testNoGrantFailsClosed() {
        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(101L), eq("payroll:read_own"), any(LocalDateTime.class)))
                .thenReturn(Collections.emptyList());

        assertFalse(rbacService.hasPermissionWithScope(101L, "payroll:read_own", null));
    }
}
