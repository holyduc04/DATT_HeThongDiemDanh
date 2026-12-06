package com.attendance.module.auth.service;

import com.attendance.exception.AppException;
import com.attendance.module.auth.dto.DepartmentMemberResponseDTO;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DepartmentMemberScopeSecurityTest {

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    @Mock
    private DataScopeService dataScopeService;

    @InjectMocks
    private DepartmentService departmentService;

    private Department testDept;
    private User authorizedUser;
    private User outsideScopeUser;

    @BeforeEach
    void setUp() {
        lenient().when(authenticatedUserService.getCurrentUser()).thenReturn(User.builder().id(1L).email("admin@congty.com").build());

        testDept = Department.builder()
                .id(10L)
                .departmentName("Phòng Kỹ thuật")
                .build();

        authorizedUser = User.builder()
                .id(100L)
                .fullName("Nguyễn Văn A")
                .email("a.nguyen@congty.com")
                .personalEmail("private_a@gmail.com")
                .citizenId("012345678901")
                .bankAccountNumber("9876543210")
                .status(com.attendance.enums.AccountStatus.ACTIVE)
                .departmentEntity(testDept)
                .build();

        outsideScopeUser = User.builder()
                .id(200L)
                .fullName("Trần Thị B")
                .email("b.tran@congty.com")
                .personalEmail("private_b@gmail.com")
                .citizenId("098765432109")
                .bankAccountNumber("1234567890")
                .status(com.attendance.enums.AccountStatus.ACTIVE)
                .departmentEntity(testDept)
                .build();
    }

    @Test
    @DisplayName("Kiểm tra scope phòng ban khi xem thành viên với quyền user:read")
    void getDepartmentMembers_FiltersByDataScope() {
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(testDept));
        // Trường hợp không có quyền truy cập phòng ban -> bị từ chối
        when(dataScopeService.canAccessDepartment(eq(10L), anyString())).thenReturn(false);
        assertThrows(AppException.class, () -> departmentService.getDepartmentMembers(10L));
        verify(userRepository, never()).findByDepartmentEntityIdIn(anyList());

        // Trường hợp có quyền user:read đối với phòng ban 10L
        when(userRepository.findByDepartmentEntityIdIn(List.of(10L)))
                .thenReturn(List.of(authorizedUser));
        when(dataScopeService.canAccessDepartment(eq(10L), anyString()))
                .thenAnswer(invocation -> "user:read".equals(invocation.getArgument(1)));

        List<DepartmentMemberResponseDTO> members = departmentService.getDepartmentMembers(10L);

        assertEquals(1, members.size(), "Chỉ 1 nhân sự thuộc phòng ban được trả về");
        assertEquals(100L, members.get(0).id());
        assertEquals("Nguyễn Văn A", members.get(0).fullName());
        assertEquals("a.nguyen@congty.com", members.get(0).email());
    }

    @Test
    @DisplayName("DepartmentMemberResponseDTO chỉ chứa các trường allowlist, không lộ bất kỳ PII nhạy cảm nào")
    void departmentMemberItem_DoesNotContainSensitivePII() throws Exception {
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(testDept));
        when(userRepository.findByDepartmentEntityIdIn(List.of(10L))).thenReturn(List.of(authorizedUser));
        when(dataScopeService.canAccessDepartment(eq(10L), anyString())).thenReturn(true);

        List<DepartmentMemberResponseDTO> members = departmentService.getDepartmentMembers(10L);
        assertFalse(members.isEmpty());

        DepartmentMemberResponseDTO item = members.get(0);
        ObjectMapper mapper = new ObjectMapper();
        String json = mapper.writeValueAsString(item);

        assertFalse(json.contains("citizenId"), "Tuyệt đối không được chứa CCCD/định danh");
        assertFalse(json.contains("bankAccountNumber"), "Tuyệt đối không được chứa số tài khoản ngân hàng");
        assertFalse(json.contains("personalEmail"), "Tuyệt đối không được chứa email cá nhân");
        assertFalse(json.contains("baseSalary"), "Tuyệt đối không được chứa lương cơ bản");
        assertFalse(json.contains("private_a@gmail.com"), "Không lộ email cá nhân trong payload");
        assertFalse(json.contains("012345678901"), "Không lộ CCCD trong payload");
    }
}
