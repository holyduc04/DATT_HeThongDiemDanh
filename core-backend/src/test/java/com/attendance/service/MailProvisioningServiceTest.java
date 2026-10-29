package com.attendance.service;

import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.MailProvisioningService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.web.client.RestTemplateBuilder;

import static org.junit.jupiter.api.Assertions.*;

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
}
