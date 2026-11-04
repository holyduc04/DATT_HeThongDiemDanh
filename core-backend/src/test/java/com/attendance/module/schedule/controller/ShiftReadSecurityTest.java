package com.attendance.module.schedule.controller;

import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.AuditLogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.time.LocalTime;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsInAnyOrder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ShiftReadSecurityTest {
    @Autowired private MockMvc mockMvc;
    @MockBean private ShiftRepository shiftRepository;
    @MockBean private AuthenticatedUserService authenticatedUserService;
    @MockBean private AuditLogService auditLogService;

    @Test
    void anonymousCannotReadShiftCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/shifts/all")).andExpect(status().isForbidden());
        verifyNoInteractions(shiftRepository);
    }

    @Test
    @WithMockUser(authorities = "schedule:read_own")
    void unrelatedGrantCannotReadShiftCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/shifts/all")).andExpect(status().isForbidden());
        verifyNoInteractions(shiftRepository);
    }

    @Test
    @WithMockUser(authorities = "shift:read")
    void readGrantCanReadShiftCatalogButCannotWrite() throws Exception {
        Shift shift = Shift.builder().id(7L).shiftName("Ca sáng")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0))
                .shiftCode("SECRET-CODE").nightAllowancePercent(30.0)
                .branch(Branch.builder().id(9L).allowedIpRanges("10.0.0.0/8")
                        .wifiSsid("private-wifi").latitude(10.0).longitude(106.0).build())
                .build();
        when(shiftRepository.findAll()).thenReturn(List.of(shift));
        mockMvc.perform(get("/api/v1/shifts/all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(7))
                .andExpect(jsonPath("$.data[0].shiftName").value("Ca sáng"))
                .andExpect(jsonPath("$.data[0].startTime").value("08:00:00"))
                .andExpect(jsonPath("$.data[0].endTime").value("17:00:00"))
                .andExpect(jsonPath("$.data[0].keys()", containsInAnyOrder(
                        "id", "shiftName", "startTime", "endTime")))
                .andExpect(jsonPath("$.data[0].branch").doesNotExist())
                .andExpect(jsonPath("$.data[0].shiftCode").doesNotExist())
                .andExpect(jsonPath("$.data[0].nightAllowancePercent").doesNotExist());
        mockMvc.perform(post("/api/v1/shifts/add").contentType("application/json")
                .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "shift:write")
    void writeGrantStillReadsAndReachesWriteEndpoint() throws Exception {
        when(shiftRepository.findAll()).thenReturn(List.of());
        when(authenticatedUserService.getCurrentUser()).thenReturn(User.builder().email("operator@test.local").build());
        when(shiftRepository.save(any(Shift.class))).thenAnswer(call -> call.getArgument(0));
        mockMvc.perform(get("/api/v1/shifts/all")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/shifts/add").contentType("application/json")
                .content("{\"shiftName\":\"Ca sáng\",\"startTime\":\"08:00:00\",\"endTime\":\"17:00:00\"}"))
                .andExpect(status().isOk());
    }
}
