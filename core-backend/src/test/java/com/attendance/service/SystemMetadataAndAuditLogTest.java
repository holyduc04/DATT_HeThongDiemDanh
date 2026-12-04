package com.attendance.service;

import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.system.dto.SystemMetadataDTO;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.system.model.SystemMetadata;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.system.repository.SystemMetadataRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.SystemMetadataService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class SystemMetadataAndAuditLogTest {

    @Mock
    private SystemMetadataRepository metadataRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @InjectMocks
    private SystemMetadataService systemMetadataService;

    @InjectMocks
    private AuditLogService auditLogService;

    @Test
    @DisplayName("SystemMetadataService ẩn nhóm BANK_PKI và key bank.* khỏi mọi API đọc/ghi công khai")
    void testSystemMetadataHidesBankPkiSecrets() {
        SystemMetadata safeItem = SystemMetadata.builder()
                .id(1L)
                .configGroup("GENERAL")
                .configKey("gracePeriodMinutes")
                .configName("Số phút ân hạn")
                .configValue("15")
                .dataType("NUMBER")
                .isSystem(true)
                .build();

        SystemMetadata secretByGroup = SystemMetadata.builder()
                .id(2L)
                .configGroup("BANK_PKI")
                .configKey("bank.default.config")
                .configName("Bank PKI")
                .configValue("{\"privateKey\":\"ENCRYPTED\"}")
                .dataType("JSON")
                .isSystem(true)
                .build();

        SystemMetadata secretByPrefix = SystemMetadata.builder()
                .id(3L)
                .configGroup("GENERAL")
                .configKey("bank.webhook.secret")
                .configName("Webhook secret")
                .configValue("secret")
                .dataType("STRING")
                .isSystem(true)
                .build();

        when(metadataRepository.findAll()).thenReturn(List.of(safeItem, secretByGroup, secretByPrefix));
        when(metadataRepository.findByConfigGroupOrderByConfigKeyAsc("GENERAL"))
                .thenReturn(List.of(safeItem, secretByPrefix));

        List<SystemMetadataDTO.Response> all = systemMetadataService.getAllMetadata();
        assertEquals(1, all.size());
        assertEquals("gracePeriodMinutes", all.get(0).getConfigKey());

        Map<String, List<SystemMetadataDTO.Response>> grouped = systemMetadataService.getAllGrouped();
        assertFalse(grouped.containsKey("BANK_PKI"));
        assertEquals(1, grouped.get("GENERAL").size());

        assertTrue(systemMetadataService.getMetadataByGroup("BANK_PKI").isEmpty());
        assertEquals(1, systemMetadataService.getMetadataByGroup("GENERAL").size());

        assertThrows(AppException.class, () -> systemMetadataService.getMetadataByKey("bank.default.config"));
        assertThrows(AppException.class, () -> systemMetadataService.getMetadataByKey("bank.webhook.secret"));

        SystemMetadataDTO.UpdateRequest secretUpdate = SystemMetadataDTO.UpdateRequest.builder()
                .configKey("bank.default.config")
                .configValue("{}")
                .build();
        assertThrows(AppException.class, () -> systemMetadataService.updateMetadata(secretUpdate));

        systemMetadataService.updateConfigValue("bank.default.config", "{}");
        verify(metadataRepository, never()).save(any());
    }

    @Test
    @DisplayName("AuditLog.normalizeJsonValue giữ JSON hợp lệ và bọc plain text thành JSON hợp lệ")
    void testNormalizeJsonValue() throws Exception {
        assertNull(AuditLog.normalizeJsonValue(null));
        assertNull(AuditLog.normalizeJsonValue("   "));

        String validJson = "{\"status\":\"APPROVED\",\"hours\":8}";
        assertEquals(validJson, AuditLog.normalizeJsonValue("  " + validJson + "  "));

        String wrapped = AuditLog.normalizeJsonValue("CheckIn: 08:00, TotalHours: 480");
        assertNotNull(wrapped);
        JsonNode node = new ObjectMapper().readTree(wrapped);
        assertEquals("CheckIn: 08:00, TotalHours: 480", node.get("detail").asText());
    }

    @Test
    @DisplayName("AuditLogService ghi đúng performedByUserId, performedByLabel và JSON oldValues/newValues")
    void testAuditLogServiceRecordWithUser() throws Exception {
        User performer = User.builder()
                .id(42L)
                .email("hr@company.com")
                .build();

        when(auditLogRepository.save(any(AuditLog.class))).thenAnswer(inv -> inv.getArgument(0));

        AuditLog saved = auditLogService.record(
                "UPDATE_USER",
                "User",
                99L,
                performer,
                "status=PENDING",
                "{\"status\":\"ACTIVE\"}"
        );

        assertEquals(42L, saved.getPerformedByUserId());
        assertEquals("hr@company.com", saved.getPerformedByLabel());
        assertEquals("hr@company.com", saved.getPerformedBy());
        assertEquals("{\"status\":\"ACTIVE\"}", saved.getNewValues());

        JsonNode oldNode = new ObjectMapper().readTree(saved.getOldValues());
        assertEquals("status=PENDING", oldNode.get("detail").asText());
        assertNotNull(saved.getCreatedAt());
    }
}
