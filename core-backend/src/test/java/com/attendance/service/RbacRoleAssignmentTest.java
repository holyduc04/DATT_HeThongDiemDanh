package com.attendance.service;

import com.attendance.enums.ErrorCode;
import com.attendance.enums.PermissionGrantSourceType;
import com.attendance.enums.PermissionGrantStatus;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.DomainPermission;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.PermissionGrant;
import com.attendance.module.auth.model.RolePermission;
import com.attendance.module.auth.model.SystemRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.UserRoleLevel;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.DomainPermissionRepository;
import com.attendance.module.auth.repository.PermissionGrantRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.repository.RolePermissionRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.repository.UserRoleLevelRepository;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.system.service.AuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RbacRoleAssignmentTest {

    @Mock private PermissionRepository permissionRepository;
    @Mock private SystemRoleRepository systemRoleRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private PermissionGrantRepository permissionGrantRepository;
    @Mock private RolePermissionRepository rolePermissionRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private DomainPermissionRepository domainPermissionRepository;
    @Mock private UserRoleLevelRepository userRoleLevelRepository;

    private RbacService rbacService;

    @BeforeEach
    void setUp() {
        rbacService = new RbacService(
                permissionRepository,
                systemRoleRepository,
                userRepository,
                auditLogService,
                permissionGrantRepository,
                rolePermissionRepository,
                departmentRepository,
                branchRepository,
                domainPermissionRepository,
                userRoleLevelRepository
        );
    }

    @Test
    void assignRolesToUser_AcceptsCanonicalRoleEmployeeAndMaterializesHrDomainGrants() {
        User actor = User.builder().id(1L).role("ROLE_ADMIN").build();
        Department hrDept = Department.builder().id(3L).departmentCode("HN-HR").domain("HR").build();
        User target = User.builder().id(1305L).role("ROLE_EMPLOYEE").departmentEntity(hrDept).build();
        SystemRole employeeRole = SystemRole.builder().id(5L).roleCode("ROLE_EMPLOYEE").roleName("Nhân viên").build();

        Permission pOwn = Permission.builder().id(63L).code("user:read_own").build();
        Permission pCheckin = Permission.builder().id(5L).code("attendance:checkin").build();
        Permission pOnboard = Permission.builder().id(85L).code("user:onboard").build();
        Permission pFaceManage = Permission.builder().id(40L).code("face:manage").build();
        Permission pAttendanceExport = Permission.builder().id(42L).code("attendance:export").build();
        Permission pSalaryRead = Permission.builder().id(82L).code("contract:salary_read").build();
        Permission pSalaryPropose = Permission.builder().id(83L).code("contract:salary_propose").build();
        Permission pTimesheetLocked = Permission.builder().id(93L).code("timesheet:read_locked").build();
        Permission pAdvanceRead = Permission.builder().id(157L).code("salary-advance:read").build();
        Permission pAdvanceCreate = Permission.builder().id(159L).code("salary-advance:create_for_employee").build();

        Map<String, Permission> mgmtPerms = Map.of(
                "contract:salary_read", pSalaryRead,
                "contract:salary_propose", pSalaryPropose,
                "timesheet:read_locked", pTimesheetLocked,
                "salary-advance:read", pAdvanceRead,
                "salary-advance:create_for_employee", pAdvanceCreate
        );

        when(userRepository.findById(1305L)).thenReturn(Optional.of(target));
        when(systemRoleRepository.findByIdIn(Set.of(5L))).thenReturn(List.of(employeeRole));
        when(userRoleLevelRepository.findByUserIdAndRoleId(1305L, 5L))
                .thenReturn(Optional.of(UserRoleLevel.builder().userId(1305L).roleId(5L).level(0).build()));
        when(permissionGrantRepository.findByUserIdAndSourceTypeAndStatus(
                1305L, PermissionGrantSourceType.ROLE, PermissionGrantStatus.ACTIVE))
                .thenReturn(List.of());
        when(rolePermissionRepository.findByRoleId(5L)).thenReturn(List.of(
                RolePermission.builder().roleId(5L).permissionId(63L).scopeType("SCOPE_SELF").build(),
                RolePermission.builder().roleId(5L).permissionId(5L).scopeType("SCOPE_SELF").build()
        ));
        when(permissionRepository.findAllById(anyIterable())).thenReturn(List.of(pOwn, pCheckin));
        when(domainPermissionRepository.findByDomain("HR")).thenReturn(List.of(
                DomainPermission.builder().domain("HR").permission(pOnboard).build(),
                DomainPermission.builder().domain("HR").permission(pFaceManage).build(),
                DomainPermission.builder().domain("HR").permission(pAttendanceExport).build()
        ));
        when(permissionRepository.findByCode(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(mgmtPerms.get(inv.getArgument(0))));
        when(permissionGrantRepository.findByUserIdAndPermissionIdAndSourceTypeAndScopeKey(
                anyLong(), anyLong(), eq(PermissionGrantSourceType.ROLE), anyString()))
                .thenReturn(Optional.empty());

        rbacService.assignRolesToUser(1L, 1305L, Set.of(5L), 0, actor);

        assertEquals("ROLE_EMPLOYEE", target.getRole());
        verify(userRoleLevelRepository).updateLevel(1305L, 5L, 0);

        ArgumentCaptor<PermissionGrant> captor = ArgumentCaptor.forClass(PermissionGrant.class);
        verify(permissionGrantRepository, atLeastOnce()).save(captor.capture());
        Set<String> grantedCodes = captor.getAllValues().stream()
                .map(grant -> grant.getPermission().getCode())
                .collect(Collectors.toSet());

        assertTrue(grantedCodes.containsAll(Set.of(
                "user:read_own",
                "attendance:checkin",
                "user:onboard",
                "face:manage",
                "attendance:export",
                "contract:salary_read",
                "contract:salary_propose",
                "timesheet:read_locked",
                "salary-advance:read",
                "salary-advance:create_for_employee"
        )));
    }

    @Test
    void assignRolesToUser_RejectsRetiredLegacyRole() {
        User actor = User.builder().id(1L).role("ROLE_ADMIN").build();
        Department hrDept = Department.builder().id(3L).departmentCode("HN-HR").domain("HR").build();
        User target = User.builder().id(1305L).role("ROLE_EMPLOYEE").departmentEntity(hrDept).build();
        SystemRole retiredRole = SystemRole.builder().id(99L).roleCode("ROLE_HR_OFFICER").roleName("Cũ").build();

        when(userRepository.findById(1305L)).thenReturn(Optional.of(target));
        when(systemRoleRepository.findByIdIn(Set.of(99L))).thenReturn(List.of(retiredRole));

        AppException ex = assertThrows(AppException.class,
                () -> rbacService.assignRolesToUser(1L, 1305L, Set.of(99L), 0, actor));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
    }
}
