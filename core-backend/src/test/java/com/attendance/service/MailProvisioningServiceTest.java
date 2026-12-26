package com.attendance.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.MailProvisioningService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.web.client.RestTemplateBuilder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MailProvisioningServiceTest {

    @Mock
    private UserRepository userRepository;

    private MailProvisioningService mailService;

    @BeforeEach
    void setUp() {
        mailService = new MailProvisioningService(
                new RestTemplateBuilder(),
                userRepository,
                new ObjectMapper(),
                1000,
                1000
        );
    }

    @Test
    void testGenerateBaseUsernameVietnamese() {
        assertEquals("an.nguyen", mailService.generateBaseUsername("Nguyễn Văn An"));
        assertEquals("ngoc.tran", mailService.generateBaseUsername("Trần Thị Bích Ngọc"));
        assertEquals("dat.le", mailService.generateBaseUsername("Lê Văn Đạt"));
        assertEquals("hai.phan", mailService.generateBaseUsername("Phan Hải"));
        assertEquals("an", mailService.generateBaseUsername("An"));
        assertEquals("user", mailService.generateBaseUsername(""));
        assertEquals("user", mailService.generateBaseUsername(null));
    }

    @Test
    void testProvisionFallbackWhenOffline() {
        MailProvisioningService.ProvisionResult result = mailService.provisionMailbox("Nguyễn Văn An", "NV001");
        assertNotNull(result);
        assertNotNull(result.getAssignedEmail());
        assertFalse(result.isExternalProvisioned());
        assertTrue(result.getAssignedEmail().endsWith("@company.local"));
        assertTrue(result.getAssignedEmail().startsWith("an.nguyen"));
    }

    @Test
    void testProvisionDuplicateNameAppendsEmployeeCode() {
        when(userRepository.findByEmailIgnoreCase("dung.nguyen@company.local"))
                .thenReturn(Optional.of(User.builder().id(1829L).email("dung.nguyen@company.local").build()));
        when(userRepository.findByEmailIgnoreCase("dung.nguyen.26003@company.local"))
                .thenReturn(Optional.empty());

        MailProvisioningService.ProvisionResult result = mailService.provisionMailbox("Nguyễn Văn Dũng", "NV26003");
        assertNotNull(result);
        assertFalse(result.isExternalProvisioned());
        assertEquals("dung.nguyen.26003@company.local", result.getAssignedEmail());
    }
}
