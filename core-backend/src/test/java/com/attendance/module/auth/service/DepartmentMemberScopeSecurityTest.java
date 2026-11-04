package com.attendance.module.auth.service;

import com.attendance.module.auth.dto.DepartmentMemberItem;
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
    @DisplayName("Chỉ trả về nhân sự thuộc visibleUserIds của quyền user:read trong cùng phòng ban")
    void getDepartmentMembers_FiltersByDataScope() {
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(testDept));
        when(userRepository.findByDepartmentEntityIdIn(List.of(10L)))
                .thenReturn(List.of(authorizedUser, outsideScopeUser));
        // Chỉ cấp quyền xem user 100L, user 200L nằm ngoài scope
        when(dataScopeService.visibleUserIds("user:read")).thenReturn(Set.of(100L));

        List<DepartmentMemberItem> members = departmentService.getDepartmentMembers(10L);

        assertEquals(1, members.size(), "Chỉ 1 nhân sự thuộc scope được trả về");
        assertEquals(100L, members.get(0).getId());
        assertEquals("Nguyễn Văn A", members.get(0).getFullName());
        assertEquals("a.nguyen@congty.com", members.get(0).getEmail());
    }

    @Test
    @DisplayName("DepartmentMemberItem chỉ chứa các trường allowlist, không lộ bất kỳ PII nhạy cảm nào")
    void departmentMemberItem_DoesNotContainSensitivePII() throws Exception {
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(testDept));
        when(userRepository.findByDepartmentEntityIdIn(List.of(10L))).thenReturn(List.of(authorizedUser));
        when(dataScopeService.visibleUserIds("user:read")).thenReturn(Set.of(100L));

        List<DepartmentMemberItem> members = departmentService.getDepartmentMembers(10L);
        assertFalse(members.isEmpty());

        DepartmentMemberItem item = members.get(0);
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
