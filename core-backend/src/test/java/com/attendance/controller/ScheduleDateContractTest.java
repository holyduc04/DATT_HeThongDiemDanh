package com.attendance.controller;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Date;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScheduleDateContractTest {
    @Autowired MockMvc mockMvc;
    @MockBean AuthenticatedUserService authenticatedUserService;
    @MockBean DataScopeService dataScopeService;
    @MockBean UserShiftScheduleRepository scheduleRepository;

    @Test
    @WithMockUser(authorities = "schedule:read_own")
    void missingEitherDateReturnsValidationError() throws Exception {
        for (String supplied : List.of("startDate", "endDate")) {
            mockMvc.perform(get("/api/v1/schedules").param(supplied, "2026-11-27"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VAL_001"))
                    .andExpect(jsonPath("$.message").value("Thiếu tham số bắt buộc"));
        }
    }

    @Test
    @WithMockUser(authorities = "schedule:assign")
    void deleteAcceptsDateOnlyAndDeletesExactSchedule() throws Exception {
        var schedule = com.attendance.module.schedule.model.UserShiftSchedule.builder().id(9L).build();
        when(dataScopeService.canAccessUser(1L, "schedule:assign")).thenReturn(true);
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(1L, Date.valueOf("2026-11-27"), 5L))
                .thenReturn(java.util.Optional.of(schedule));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/schedules")
                        .param("userId", "1").param("shiftId", "5").param("scheduleDate", "2026-11-27"))
                .andExpect(status().isOk());
        org.mockito.Mockito.verify(scheduleRepository).delete(schedule);
    }

    @Test
    @WithMockUser(authorities = "schedule:assign")
    void deleteRejectsDateTimeAndMissingDate() throws Exception {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/schedules")
                .param("userId", "1").param("shiftId", "5");
        mockMvc.perform(request).andExpect(status().isBadRequest());
        mockMvc.perform(request.param("scheduleDate", "2026-11-27T00:00:00Z"))
                .andExpect(status().isBadRequest());
        org.mockito.Mockito.verifyNoInteractions(scheduleRepository);
    }

    @Test
    @WithMockUser(authorities = "schedule:read_own")
    void acceptsDateOnlyParameters() throws Exception {
        when(authenticatedUserService.getCurrentUser()).thenReturn(User.builder().id(1L).build());
        when(dataScopeService.visibleUserIds("schedule:read")).thenReturn(Set.of());
        when(dataScopeService.visibleUserIds("schedule:assign")).thenReturn(Set.of());
        when(scheduleRepository.findByUserIdInAndScheduleDateBetween(eq(Set.of()),
                eq(Date.valueOf("2026-11-25")), eq(Date.valueOf("2026-11-26"))))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/v1/schedules")
                        .param("startDate", "2026-11-25")
                        .param("endDate", "2026-11-26"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @WithMockUser(authorities = "schedule:read_own")
    void rejectsDateTimeInputAsClientError() throws Exception {
        mockMvc.perform(get("/api/v1/schedules")
                        .param("startDate", "2026-11-25T00:00:00Z")
                        .param("endDate", "2026-11-26"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @WithMockUser(authorities = "user:read")
    void unsupportedPersonnelDetailMethodReturns405() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users/1327"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("SYS_004"));
    }
}
