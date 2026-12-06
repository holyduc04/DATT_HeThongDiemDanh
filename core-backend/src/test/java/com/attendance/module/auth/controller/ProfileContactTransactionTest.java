package com.attendance.module.auth.controller;

import com.attendance.module.auth.dto.ContactUpdateRequest;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.AuditLogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.hamcrest.Matchers.aMapWithSize;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileContactTransactionTest {
    @Autowired private ProfileController profileController;
    @Autowired private UserRepository userRepository;
    @Autowired private MockMvc mockMvc;
    @MockBean private AuthenticatedUserService authenticatedUserService;
    @MockBean private AuditLogService auditLogService;

    @Test
    @WithMockUser(authorities = "user:update_contact_own")
    void auditFailureRollsBackContactUpdate() {
        User user = userRepository.save(User.builder().email("contact-rollback@example.org")
                .fullName("Rollback Test").phoneNumber("0912345678")
                .personalEmail("old@example.org").build());
        when(authenticatedUserService.getCurrentUser()).thenReturn(user);
        doThrow(new IllegalStateException("audit unavailable")).when(auditLogService)
                .record(eq("UPDATE_OWN_CONTACT"), eq("User"), eq(user.getId()), any(User.class), isNull(), anyString());

        assertThrows(IllegalStateException.class, () -> profileController.updateContact(
                new ContactUpdateRequest("0987654321", "new@example.org")));

        User persisted = userRepository.findById(user.getId()).orElseThrow();
        assertEquals("0912345678", persisted.getPhoneNumber());
        assertEquals("old@example.org", persisted.getPersonalEmail());
    }

    @Test
    @WithMockUser(authorities = "user:update_contact_own")
    void securityChainAllowsContactUpdateWithoutProfileReadGrant() throws Exception {
        User user = userRepository.save(User.builder().email("contact-security@example.org")
                .fullName("Security Test").build());
        when(authenticatedUserService.getCurrentUser()).thenReturn(user);

        mockMvc.perform(get("/api/v1/profile")).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/profile/contact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneNumber\":\"0987654321\",\"personalEmail\":\"new@example.org\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", aMapWithSize(2)));
    }
}
