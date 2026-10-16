package com.attendance.controller;

import com.attendance.model.AuditLog;
import com.attendance.model.Department;
import com.attendance.model.User;
import com.attendance.repository.AuditLogRepository;
import com.attendance.repository.UserRepository;
import com.attendance.service.DataScopeService;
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
    private UserRepository userRepository;

    @MockBean
    private AuditLogRepository auditLogRepository;

    @Test
    @DisplayName("GET /api/v1/admin/users - Phân trang thành công với search, departmentId, branchId, status")
    @WithMockUser(authorities = {"ADMIN", "user:read"})
    void testGetUsersPaged_Success() throws Exception {
        when(dataScopeService.currentTenantId()).thenReturn(1L);
        when(dataScopeService.visibleUserIds()).thenReturn(Set.of(10L, 20L));

        Department dept = Department.builder().id(2L).departmentName("CNTT").departmentCode("IT").build();
        User u1 = User.builder()
                .id(10L)
                .tenantId(1L)
                .fullName("Nguyen Van A")
                .email("a@example.com")
                .employeeCode("NV001")
                .departmentEntity(dept)
                .status(com.attendance.enums.AccountStatus.ACTIVE)
                .build();

        when(userRepository.findUsersPaged(
                eq(1L),
                eq(Set.of(10L, 20L)),
                eq("Nguyen"),
                eq(2L),
                isNull(),
                eq("ACTIVE"),
                any(Pageable.class)
        )).thenReturn(new PageImpl<>(List.of(u1)));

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
        when(dataScopeService.visibleUserIds()).thenReturn(Set.of());

        mockMvc.perform(get("/api/v1/admin/users")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("GET /api/v1/admin/audit-logs - Phân trang nhật ký kiểm toán với page và size")
    @WithMockUser(authorities = {"ADMIN", "audit:read"})
    void testGetAuditLogsPaged_Success() throws Exception {
        when(dataScopeService.currentTenantId()).thenReturn(1L);

        AuditLog log = AuditLog.builder()
                .id(1L)
                .tenantId(1L)
                .action("CREATE_USER")
                .entityName("User")
                .performedBy("admin@test.com")
                .timestamp(new Timestamp(System.currentTimeMillis()))
                .build();

        when(auditLogRepository.searchAuditLogs(
                eq(1L),
                isNull(),
                isNull(),
                isNull(),
                any(Pageable.class)
        )).thenReturn(List.of(log));

        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .param("page", "0")
                        .param("size", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].action").value("CREATE_USER"));
    }
}
