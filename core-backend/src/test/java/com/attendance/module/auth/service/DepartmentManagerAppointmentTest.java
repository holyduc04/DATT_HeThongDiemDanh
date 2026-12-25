package com.attendance.module.auth.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.dto.DepartmentRequestDTO;
import com.attendance.module.auth.dto.DepartmentResponseDTO;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.SystemRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.AuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DepartmentManagerAppointmentTest {

    @Mock private DepartmentRepository departmentRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuthenticatedUserService authenticatedUserService;
    @Mock private DataScopeService dataScopeService;
    @Mock private RbacService rbacService;
    @Mock private SystemRoleRepository systemRoleRepository;
    @Mock private AuditLogService auditLogService;

    private DepartmentService departmentService;
    private User actor;
    private Branch hanoiBranch;
    private Department salesDept;
    private Department techDept;
    private Department boardDept;

    @BeforeEach
    void setUp() {
        departmentService = new DepartmentService(
                departmentRepository, branchRepository, userRepository, authenticatedUserService, dataScopeService);
        ReflectionTestUtils.setField(departmentService, "rbacService", rbacService);
        ReflectionTestUtils.setField(departmentService, "systemRoleRepository", systemRoleRepository);
        ReflectionTestUtils.setField(departmentService, "auditLogService", auditLogService);

        actor = User.builder().id(1L).email("admin@congty.com").fullName("Admin").build();
        hanoiBranch = Branch.builder().id(4L).branchCode("HN").branchName("Chi nhánh Hà Nội").build();
        salesDept = Department.builder().id(5L).departmentCode("HN-SALES").departmentName("Phòng Kinh doanh")
                .domain("BUSINESS").branch(hanoiBranch).status(AccountStatus.ACTIVE).build();
        techDept = Department.builder().id(13L).departmentCode("HN-TECH").departmentName("Phòng Kỹ thuật & Triển khai")
                .domain("TECH").branch(hanoiBranch).status(AccountStatus.ACTIVE).build();
        boardDept = Department.builder().id(1L).departmentCode("HN-BGD").departmentName("Ban Giám đốc")
                .domain("GENERAL").branch(hanoiBranch).status(AccountStatus.ACTIVE).build();

        lenient().when(authenticatedUserService.getCurrentUser()).thenReturn(actor);
        lenient().when(departmentRepository.save(any(Department.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("1. Chặn bổ nhiệm nhân sự ở phòng ban khác làm trưởng phòng")
    void assignManager_blocksUserFromDifferentDepartment() {
        User salesManager = User.builder().id(3L).email("manager.hn@demo.local").fullName("Trần Quốc Bảo")
                .role("ROLE_MANAGER").status(AccountStatus.ACTIVE).branch(hanoiBranch).departmentEntity(salesDept).build();

        when(departmentRepository.findById(13L)).thenReturn(Optional.of(techDept));
        when(userRepository.findById(3L)).thenReturn(Optional.of(salesManager));

        assertThatThrownBy(() -> departmentService.assignManager(13L, 3L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("phải trực thuộc");
        verify(departmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("2. Chặn 1 nhân sự kiêm nhiệm làm trưởng phòng của 2 phòng ban đang hoạt động")
    void assignManager_blocksUserAlreadyManagingAnotherActiveDepartment() {
        User manager = User.builder().id(3L).email("manager.hn@demo.local").fullName("Trần Quốc Bảo")
                .role("ROLE_MANAGER").status(AccountStatus.ACTIVE).branch(hanoiBranch).departmentEntity(techDept).build();

        when(departmentRepository.findById(13L)).thenReturn(Optional.of(techDept));
        when(userRepository.findById(3L)).thenReturn(Optional.of(manager));
        when(departmentRepository.findByManagerId(3L)).thenReturn(List.of(salesDept));

        assertThatThrownBy(() -> departmentService.assignManager(13L, 3L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("tối đa 1 phòng ban");
    }

    @Test
    @DisplayName("3. Chặn Thực tập sinh, Quản trị viên IT và tài khoản đã khóa")
    void assignManager_blocksInternAdminAndInactiveUsers() {
        User intern = User.builder().id(20L).role("ROLE_INTERN").status(AccountStatus.ACTIVE)
                .branch(hanoiBranch).departmentEntity(techDept).build();
        User admin = User.builder().id(21L).role("ROLE_ADMIN").status(AccountStatus.ACTIVE)
                .branch(hanoiBranch).departmentEntity(techDept).build();
        User inactive = User.builder().id(22L).role("ROLE_EMPLOYEE").status(AccountStatus.INACTIVE)
                .branch(hanoiBranch).departmentEntity(techDept).build();

        when(departmentRepository.findById(13L)).thenReturn(Optional.of(techDept));
        when(userRepository.findById(20L)).thenReturn(Optional.of(intern));
        when(userRepository.findById(21L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(22L)).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> departmentService.assignManager(13L, 20L))
                .isInstanceOf(AppException.class).hasMessageContaining("Thực tập sinh");
        assertThatThrownBy(() -> departmentService.assignManager(13L, 21L))
                .isInstanceOf(AppException.class).hasMessageContaining("Quản trị viên IT");
        assertThatThrownBy(() -> departmentService.assignManager(13L, 22L))
                .isInstanceOf(AppException.class).hasMessageContaining("đang hoạt động");
    }

    @Test
    @DisplayName("4. Ban Giám đốc (GENERAL) chỉ cho phép bổ nhiệm ROLE_DIRECTOR thuộc phòng đó")
    void assignManager_generalDepartmentRequiresDirector() {
        User empInBoard = User.builder().id(30L).role("ROLE_EMPLOYEE").status(AccountStatus.ACTIVE)
                .branch(hanoiBranch).departmentEntity(boardDept).build();

        when(departmentRepository.findById(1L)).thenReturn(Optional.of(boardDept));
        when(userRepository.findById(30L)).thenReturn(Optional.of(empInBoard));
        when(departmentRepository.findByManagerId(30L)).thenReturn(List.of());

        assertThatThrownBy(() -> departmentService.assignManager(1L, 30L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Giám đốc");
    }

    @Test
    @DisplayName("5. Chặn bổ nhiệm trưởng phòng ngay khi tạo phòng ban mới (chưa có nhân sự)")
    void createDepartment_rejectsInitialManagerAssignment() {
        DepartmentRequestDTO req = new DepartmentRequestDTO();
        req.setDepartmentCode("NEW-DEPT");
        req.setDepartmentName("Phòng Mới");
        req.setManagerId(3L);

        when(departmentRepository.existsByDepartmentCode("NEW-DEPT")).thenReturn(false);

        assertThatThrownBy(() -> departmentService.createDepartment(req))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("mới khởi tạo chưa có nhân sự");
    }

    @Test
    @DisplayName("6. Bổ nhiệm nhân viên trong phòng đi lên: tự nâng ROLE_MANAGER (level 1) và ghi AuditLog")
    void assignManager_promotesInDepartmentEmployeeAndAudits() {
        User emp = User.builder().id(40L).email("dev@demo.local").fullName("Nguyễn Dev")
                .role("ROLE_EMPLOYEE").status(AccountStatus.ACTIVE).branch(hanoiBranch).departmentEntity(techDept).build();
        SystemRole managerRole = SystemRole.builder().id(4L).roleCode("ROLE_MANAGER").build();

        when(departmentRepository.findById(13L)).thenReturn(Optional.of(techDept));
        when(userRepository.findById(40L)).thenReturn(Optional.of(emp));
        when(departmentRepository.findByManagerId(40L)).thenReturn(List.of());
        when(systemRoleRepository.findByRoleCode("ROLE_MANAGER")).thenReturn(Optional.of(managerRole));
        when(userRepository.countByDepartmentEntityId(13L)).thenReturn(1L);

        DepartmentResponseDTO res = departmentService.assignManager(13L, 40L);

        assertThat(res.getManagerId()).isEqualTo(40L);
        verify(rbacService).assignRolesToUser(1L, 40L, Set.of(4L), 1, actor);
        verify(auditLogService).record("ASSIGN_DEPARTMENT_MANAGER", "Department", 13L, actor, null, "dev@demo.local");
    }

    @Test
    @DisplayName("7. Miễn nhiệm trưởng phòng gỡ manager_id = null và ghi AuditLog")
    void unassignManager_clearsManagerAndAudits() {
        User currentManager = User.builder().id(3L).email("manager.hn@demo.local").fullName("Trần Quốc Bảo").build();
        salesDept.setManager(currentManager);

        when(departmentRepository.findById(5L)).thenReturn(Optional.of(salesDept));
        when(userRepository.countByDepartmentEntityId(5L)).thenReturn(2L);

        DepartmentResponseDTO res = departmentService.unassignManager(5L);

        assertThat(res.getManagerId()).isNull();
        verify(auditLogService).record("UNASSIGN_DEPARTMENT_MANAGER", "Department", 5L, actor, "manager.hn@demo.local", null);
    }

    @Test
    @DisplayName("8. Đổi managerId qua updateDepartment yêu cầu quyền org:structure_approve")
    void updateDepartment_changingManagerRequiresStructureApprovePermission() {
        DepartmentRequestDTO req = new DepartmentRequestDTO();
        req.setManagerId(40L);

        when(departmentRepository.findById(13L)).thenReturn(Optional.of(techDept));
        when(dataScopeService.canAccessDepartment(13L, "org:structure_approve")).thenReturn(false);

        assertThatThrownBy(() -> departmentService.updateDepartment(13L, req))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FORBIDDEN);
    }
}
