package com.attendance.controller;

import com.attendance.module.system.dto.SystemHealthResponseDTO;
import com.attendance.module.system.dto.SystemMetricsResponseDTO;
import com.attendance.module.system.service.SystemMonitoringService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class SystemMonitoringControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SystemMonitoringService systemMonitoringService;

    @Test
    @DisplayName("Quyền system:monitoring không thay thế system:config")
    @WithMockUser(authorities = "system:monitoring")
    void testSystemMonitoringAuthority_Allowed() throws Exception {
        SystemHealthResponseDTO mockHealth = SystemHealthResponseDTO.builder()
                .backendStatus("UP")
                .build();
        when(systemMonitoringService.getSystemHealth()).thenReturn(mockHealth);

        mockMvc.perform(get("/api/v1/system/monitoring/health"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("API quản lý nhiều doanh nghiệp đã ngừng phục vụ")
    @WithMockUser(authorities = "system:config")
    void retiredTenantManagementEndpointIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/system/tenants"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Tài khoản có quyền system:config truy cập thành công")
    @WithMockUser(authorities = "system:config")
    void testSystemConfigAuthority_Allowed() throws Exception {
        SystemHealthResponseDTO mockHealth = SystemHealthResponseDTO.builder()
                .backendStatus("UP")
                .build();
        when(systemMonitoringService.getSystemHealth()).thenReturn(mockHealth);

        mockMvc.perform(get("/api/v1/system/monitoring/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("Tài khoản nhân viên ROLE_EMPLOYEE không có quyền bị từ chối 403 Forbidden")
    @WithMockUser(roles = "EMPLOYEE")
    void testEmployeeRole_Forbidden() throws Exception {
        mockMvc.perform(get("/api/v1/system/monitoring/health"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/system/monitoring/metrics"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Yêu cầu chưa xác thực (Unauthenticated) bị từ chối truy cập")
    void testUnauthenticated_Denied() throws Exception {
        mockMvc.perform(get("/api/v1/system/monitoring/health"))
                .andExpect(status().isForbidden());
    }
}
