package com.attendance.controller;

import com.attendance.enums.AccountStatus;

import com.attendance.module.system.model.AuditLog;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.AuthenticatedUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class AdminControllerPaginationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DataScopeService dataScopeService;

    @MockBean
    private AuthenticatedUserService authenticatedUserService;

    @MockBean
    private UserRepository userRepository;

    @MockBean
    private AuditLogRepository auditLogRepository;

    @Test
    @DisplayName("GET /api/v1/admin/users - Phân trang thành công với search, departmentId, branchId, status")
    @WithMockUser(authorities = {"ADMIN", "user:read"})
    void testGetUsersPaged_Success() throws Exception {
        when(dataScopeService.currentTenantId()).thenReturn(1L);
        when(dataScopeService.visibleUserIds("user:read")).thenReturn(Set.of(10L, 20L));

        Department dept = Department.builder().id(2L).departmentName("CNTT").departmentCode("IT").build();
        User u1 = User.builder()
                .id(10L)
                .fullName("Nguyen Van A")
                .email("a@example.com")
                .employeeCode("NV001")
                .departmentEntity(dept)
                .status(com.attendance.enums.AccountStatus.ACTIVE)
                .build();

        when(userRepository.findUsersPaged(eq(Set.of(10L, 20L)), eq("Nguyen"), eq(2L), isNull(), eq("ACTIVE"), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(u1)));

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("page", "0")
                        .param("size", "10")
                        .param("search", "Nguyen")
                        .param("departmentId", "2")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].id").value(10))
                .andExpect(jsonPath("$.data.content[0].fullName").value("Nguyen Van A"))
                .andExpect(jsonPath("$.data.content[0].employeeCode").value("NV001"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/users - Không có quyền xem bất kỳ ai (visibleUserIds empty) trả về trang rỗng")
    @WithMockUser(authorities = {"ADMIN", "user:read"})
    void testGetUsersPaged_EmptyScope() throws Exception {
        when(dataScopeService.currentTenantId()).thenReturn(1L);
        when(dataScopeService.visibleUserIds("user:read")).thenReturn(Set.of());

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @WithMockUser(authorities = "user:onboard")
    void onboardingCanReadCoreRosterWithoutPrivateFields() throws Exception {
        User target = User.builder().id(21L).fullName("HR User").email("hr@example.invalid")
                .citizenId("099999999999").personalEmail("private@example.invalid")
                .phoneNumber("0900000000").bankAccountNumber("123456789").build();
        when(authenticatedUserService.getCurrentUser()).thenReturn(User.builder().id(1L).build());
        when(dataScopeService.visibleUserIds("user:onboard")).thenReturn(Set.of(21L));
        when(userRepository.findUsersPaged(eq(Set.of(21L)), isNull(), isNull(), isNull(), isNull(),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of(target)));

        mockMvc.perform(get("/api/v1/admin/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].fullName").value("HR User"))
                .andExpect(jsonPath("$.data.content[0].citizenId").value(nullValue()))
                .andExpect(jsonPath("$.data.content[0].personalEmail").value(nullValue()))
                .andExpect(jsonPath("$.data.content[0].bankAccountNumber").value(nullValue()));
    }

    @Test
    @WithMockUser(authorities = "user:read_own")
    void selfServiceCannotReadPersonnelRoster() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/v1/admin/audit-logs - Phân trang nhật ký kiểm toán với page và size")
    @WithMockUser(authorities = {"ADMIN", "audit:read"})
    void testGetAuditLogsPaged_Success() throws Exception {
        when(dataScopeService.currentTenantId()).thenReturn(1L);

        AuditLog log = AuditLog.builder()
                .id(1L)
                .action("CREATE_USER")
                .entityName("User")
                .performedByLabel("admin@test.com")
                .createdAt(new Timestamp(System.currentTimeMillis()))
                .build();

        when(auditLogRepository.searchAuditLogs(isNull(), isNull(), isNull(), any(Pageable.class))).thenReturn(List.of(log));

        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .param("page", "0")
                        .param("size", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].action").value("CREATE_USER"))
                .andExpect(jsonPath("$.data[0].performedBy").value("admin@test.com"))
                .andExpect(jsonPath("$.data[0].performedByLabel").value("admin@test.com"))
                .andExpect(jsonPath("$.data[0].createdAt").isNotEmpty());
    }
}
