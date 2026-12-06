package com.attendance.service;

import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.PermissionGrantRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.repository.RolePermissionRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.PermissionGrant;
import com.attendance.module.auth.model.User;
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
    private UserRepository userRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private PermissionGrantRepository permissionGrantRepository;

    @Mock
    private RolePermissionRepository rolePermissionRepository;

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
                .role("ROLE_EMPLOYEE")
                .build();

        managerUser = User.builder()
                .id(202L)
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
        PermissionGrant selfGrant = PermissionGrant.builder()
                .id(1L)
                .userId(101L)
                .permission(readBankPerm)
                .scopeType("SCOPE_SELF")
                .scopeKey("SELF")
                .build();

        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(101L), eq("user:read_bank_details"), any(LocalDateTime.class)))
                .thenReturn(List.of(selfGrant));

        // Tài nguyên thuộc chính mình
        ResourceContext ownResource = ResourceContext.builder()

                .ownerUserId(101L)
                .build();

        // Tài nguyên của người khác (ID 102)
        ResourceContext otherResource = ResourceContext.builder()

                .ownerUserId(102L)
                .build();

        assertTrue(rbacService.hasPermissionWithScope(101L, "user:read_bank_details", ownResource));
        assertFalse(rbacService.hasPermissionWithScope(101L, "user:read_bank_details", otherResource));
    }

    @Test
    @DisplayName("SCOPE_DEPT_DIRECT: Trưởng phòng chỉ được duyệt tài nguyên trong phòng trực tiếp")
    void testScopeDeptDirect_AllowsTargetDept_RejectsOtherDept() {
        PermissionGrant deptGrant = PermissionGrant.builder()
                .id(2L)
                .userId(202L)
                .permission(approveLeavePerm)
                .scopeType("SCOPE_DEPT_DIRECT")
                .scopeKey("DEPT:10")
                .departmentId(10L)
                .build();

        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(202L), eq("leave:approve"), any(LocalDateTime.class)))
                .thenReturn(List.of(deptGrant));

        // Tài nguyên thuộc Department 10
        ResourceContext matchingDept = ResourceContext.builder()

                .departmentId(10L)
                .build();

        // Tài nguyên thuộc Department 20
        ResourceContext otherDept = ResourceContext.builder()

                .departmentId(20L)
                .build();

        assertTrue(rbacService.hasPermissionWithScope(202L, "leave:approve", matchingDept));
        assertFalse(rbacService.hasPermissionWithScope(202L, "leave:approve", otherDept));
    }

    @Test
    @DisplayName("SCOPE_TENANT: Phạm vi toàn doanh nghiệp không phụ thuộc mã tenant")
    void testScopeTenant_AllowsCompanyResource() {
        PermissionGrant tenantGrant = PermissionGrant.builder()
                .id(3L)
                .userId(202L)
                .permission(approveLeavePerm)
                .scopeType("SCOPE_TENANT")
                .scopeKey("TENANT")
                .build();

        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(202L), eq("leave:approve"), any(LocalDateTime.class)))
                .thenReturn(List.of(tenantGrant));

        ResourceContext companyResource = ResourceContext.builder()
                .departmentId(99L)
                .build();

        assertTrue(rbacService.hasPermissionWithScope(202L, "leave:approve", companyResource));
    }

    @Test
    @DisplayName("SCOPE_UNIT_TREE: Phạm vi cây đơn vị bao gồm phòng con thực tế")
    void testScopeUnitTree_AllowsDescendantDepartment() {
        PermissionGrant treeGrant = PermissionGrant.builder()
                .userId(202L)
                .permission(approveLeavePerm)
                .scopeType("SCOPE_UNIT_TREE")
                .scopeKey("DEPARTMENT_TREE:10")
                .departmentId(10L)
                .build();
        when(permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                eq(202L), eq("leave:approve"), any(LocalDateTime.class)))
                .thenReturn(List.of(treeGrant));
        when(departmentRepository.findSubtreeIds(List.of(10L))).thenReturn(List.of(10L, 11L));

        assertTrue(rbacService.hasPermissionWithScope(202L, "leave:approve",
                ResourceContext.builder().departmentId(11L).build()));
        assertFalse(rbacService.hasPermissionWithScope(202L, "leave:approve",
                ResourceContext.builder().departmentId(12L).build()));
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
