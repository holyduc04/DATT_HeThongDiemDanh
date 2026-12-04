package com.attendance.service;

import com.attendance.exception.AppException;
import com.attendance.module.auth.dto.DepartmentMemberResponseDTO;
import com.attendance.module.auth.dto.UserResponseDTO;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.DepartmentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DepartmentMemberPrivacyTest {
    @Mock DepartmentRepository departmentRepository;
    @Mock BranchRepository branchRepository;
    @Mock UserRepository userRepository;
    @Mock AuthenticatedUserService authenticatedUserService;
    @Mock DataScopeService dataScopeService;
    @InjectMocks DepartmentService service;

    private void existingDepartment() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(User.builder().id(1L).build());
        when(departmentRepository.findById(16L)).thenReturn(Optional.of(Department.builder().id(16L).build()));
    }

    @Test
    void rejectsMembersWhenNoGrantCoversDepartment() {
        existingDepartment();
        assertThrows(AppException.class, () -> service.getDepartmentMembers(16L));
        verify(userRepository, never()).findByDepartmentEntityIdIn(anyList());
    }

    @Test
    void authorizedRosterOmitsPrivateIdentityAndPaymentFields() throws Exception {
        existingDepartment();
        when(dataScopeService.canAccessDepartment(eq(16L), anyString()))
                .thenAnswer(invocation -> "user:onboard".equals(invocation.getArgument(1)));
        User member = User.builder().id(2L).fullName("HR User").email("hr@example.invalid")
                .personalEmail("private@example.invalid").phoneNumber("0900000000")
                .citizenId("099999999999").bankAccountNumber("123456789").build();
        when(userRepository.findByDepartmentEntityIdIn(List.of(16L))).thenReturn(List.of(member));

        List<DepartmentMemberResponseDTO> roster = service.getDepartmentMembers(16L);
        String json = new ObjectMapper().writeValueAsString(roster);
        assertEquals(1, roster.size());
        assertEquals("HR User", roster.getFirst().fullName());
        assertFalse(json.contains("personalEmail"));
        assertFalse(json.contains("phoneNumber"));
        assertFalse(json.contains("citizenId"));
        assertFalse(json.contains("bankAccount"));
        assertFalse(json.contains("private@example.invalid"));
    }

    @Test
    void corePersonnelProjectionOmitsPrivateFields() {
        User member = User.builder().id(2L).fullName("HR User").email("hr@example.invalid")
                .personalEmail("private@example.invalid").phoneNumber("0900000000")
                .citizenId("099999999999").bankAccountNumber("123456789").build();
        UserResponseDTO core = UserResponseDTO.fromEntityCore(member);
        assertEquals("HR User", core.getFullName());
        assertNull(core.getPersonalEmail());
        assertNull(core.getPhoneNumber());
        assertNull(core.getCitizenId());
        assertNull(core.getBankAccountNumber());
    }
}
