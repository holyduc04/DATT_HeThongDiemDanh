package com.attendance.module.auth.controller;

import com.attendance.config.SecurityConfig;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.security.JwtAuthenticationFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProfileController.class, excludeFilters = @ComponentScan.Filter(
        type = FilterType.ASSIGNABLE_TYPE, classes = {SecurityConfig.class, JwtAuthenticationFilter.class}))
@Import(ProfileControllerContactTest.MethodSecurity.class)
class ProfileControllerContactTest {
    @TestConfiguration
    @EnableMethodSecurity
    static class MethodSecurity {}

    @Autowired private MockMvc mockMvc;
    @MockBean private AuthenticatedUserService authenticatedUserService;
    @MockBean private UserRepository userRepository;
    @MockBean private AuditLogService auditLogService;

    private User current;

    @BeforeEach
    void setup() {
        current = User.builder().id(42L).email("work@example.org")
                .phoneNumber("0912345678").personalEmail("old@example.org").fullName("Original")
                .citizenId("012345678901").dateOfBirth(LocalDate.of(1990, 1, 1)).build();
        when(authenticatedUserService.getCurrentUser()).thenReturn(current);
        when(userRepository.save(any(User.class))).thenAnswer(call -> call.getArgument(0));
    }

    private void send(String json, int expectedStatus) throws Exception {
        mockMvc.perform(put("/api/v1/profile/contact").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    @WithMockUser(authorities = "user:read_own")
    void requiresContactGrant() throws Exception {
        send("{\"phoneNumber\":\"0987654321\",\"personalEmail\":\"new@example.org\"}", 403);
        verifyNoInteractions(userRepository, auditLogService);
    }

    @Test
    void requiresAuthentication() throws Exception {
        send("{\"phoneNumber\":\"0987654321\",\"personalEmail\":\"new@example.org\"}", 401);
        verifyNoInteractions(userRepository, auditLogService);
    }

    @Test
    @WithMockUser(authorities = "user:update_contact_own")
    void updatesOnlyAuthenticatedUserContactWithoutAuditPii() throws Exception {
        mockMvc.perform(put("/api/v1/profile/contact").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneNumber\":\" 0987654321 \",\"personalEmail\":\" new@example.org \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", aMapWithSize(2)))
                .andExpect(jsonPath("$.data.phoneNumber").value("0987654321"))
                .andExpect(jsonPath("$.data.personalEmail").value("new@example.org"));
        verify(userRepository).save(same(current));
        verify(auditLogService).record(eq("UPDATE_OWN_CONTACT"), eq("User"), eq(42L), same(current),
                isNull(), eq("phoneChanged=true,personalEmailChanged=true"));
    }

    @Test
    @WithMockUser(authorities = "user:update_contact_own")
    void rejectsInvalidAndUnexpectedFields() throws Exception {
        send("{\"phoneNumber\":\"123\",\"personalEmail\":\"new@example.org\"}", 400);
        send("{\"phoneNumber\":\"+123456789012345\",\"personalEmail\":\"new@example.org\"}", 400);
        send("{\"phoneNumber\":\"0987654321\",\"personalEmail\":\"bad@@example.org\"}", 400);
        send("{\"phoneNumber\":\"0987654321\"}", 400);
        send("{\"phoneNumber\":\"0987654321\",\"personalEmail\":\"new@example.org\",\"email\":\"hijack@example.org\"}", 400);
        send("{\"phoneNumber\":\"0987654321\",\"personalEmail\":\"new@example.org\",\"userId\":999}", 400);
        verify(userRepository, never()).save(any());
        verifyNoInteractions(auditLogService);
    }

    @Test
    @WithMockUser(authorities = "user:update_contact_own")
    void emptyStringsClearBothContactFields() throws Exception {
        mockMvc.perform(put("/api/v1/profile/contact").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneNumber\":\"  \",\"personalEmail\":\" \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", aMapWithSize(2)))
                .andExpect(jsonPath("$.data.phoneNumber").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.personalEmail").value(org.hamcrest.Matchers.nullValue()));
        verify(userRepository).save(argThat(user -> user.getPhoneNumber() == null && user.getPersonalEmail() == null));
        verify(auditLogService).record(eq("UPDATE_OWN_CONTACT"), eq("User"), eq(42L), same(current),
                isNull(), eq("phoneChanged=true,personalEmailChanged=true"));
    }
}
