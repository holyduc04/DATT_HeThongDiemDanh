package com.attendance.module.system.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.dto.SystemMetadataDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.model.SystemMetadata;
import com.attendance.module.system.repository.PolicyRepository;
import com.attendance.module.system.repository.SystemMetadataRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SystemMetadataServiceTest {

    private SystemMetadataRepository metadataRepository;
    private AuditLogService auditLogService;
    private AuthenticatedUserService authenticatedUserService;
    private PolicyRepository policyRepository;
    private PolicyService policyService;
    private SystemMetadataService service;
    private User actor;

    @BeforeEach
    void setUp() {
        metadataRepository = mock(SystemMetadataRepository.class);
        auditLogService = mock(AuditLogService.class);
        authenticatedUserService = mock(AuthenticatedUserService.class);
        policyRepository = mock(PolicyRepository.class);
        policyService = mock(PolicyService.class);

        service = new SystemMetadataService(metadataRepository);
        ReflectionTestUtils.setField(service, "auditLogService", auditLogService);
        ReflectionTestUtils.setField(service, "authenticatedUserService", authenticatedUserService);
        ReflectionTestUtils.setField(service, "policyRepository", policyRepository);
        ReflectionTestUtils.setField(service, "policyService", policyService);

        actor = User.builder().id(1L).fullName("Nguyễn Minh Anh").build();
        when(authenticatedUserService.getCurrentUser()).thenReturn(actor);
    }

    @Test
    @DisplayName("1. updateMetadata ghi AuditLog đầy đủ và tự đăng Thông báo khi publishAnnouncement=true")
    void updateMetadataRecordsAuditAndPublishesAnnouncement() {
        SystemMetadata item = SystemMetadata.builder()
                .id(10L)
                .configGroup("ATTENDANCE_RULES")
                .configKey("attendance_grace_period_late_minutes")
                .configName("Thời gian ân hạn đi muộn (phút)")
                .configValue("10")
                .dataType("NUMBER")
                .build();
        Policy linkedPolicy = Policy.builder()
                .id(5L)
                .title("Quy chế mới về thời gian làm việc")
                .build();

        when(metadataRepository.findByConfigKey("attendance_grace_period_late_minutes")).thenReturn(Optional.of(item));
        when(metadataRepository.save(any(SystemMetadata.class))).thenAnswer(inv -> inv.getArgument(0));
        when(policyRepository.findById(5L)).thenReturn(Optional.of(linkedPolicy));

        SystemMetadataDTO.UpdateRequest req = SystemMetadataDTO.UpdateRequest.builder()
                .configKey("attendance_grace_period_late_minutes")
                .configValue("15")
                .reason("Áp dụng theo quyết định mới của Ban Giám đốc")
                .sourcePolicyId(5L)
                .publishAnnouncement(true)
                .acknowledgedResponsibility(true)
                .build();

        SystemMetadataDTO.Response res = service.updateMetadata(req);

        assertEquals("15", res.getConfigValue());

        ArgumentCaptor<String> newJsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(auditLogService).record(
                eq("UPDATE_SYSTEM_METADATA"),
                eq("system_metadata"),
                eq(10L),
                eq(actor),
                contains("\"oldValue\":\"10\""),
                newJsonCaptor.capture());
        String newJson = newJsonCaptor.getValue();
        assertTrue(newJson.contains("\"newValue\":\"15\""));
        assertTrue(newJson.contains("\"sourcePolicyId\":5"));
        assertTrue(newJson.contains("\"acknowledgedResponsibility\":true"));
        assertTrue(newJson.contains("\"publishAnnouncement\":true"));

        ArgumentCaptor<PolicyDTO.Request> annCaptor = ArgumentCaptor.forClass(PolicyDTO.Request.class);
        verify(policyService).create(annCaptor.capture());
        PolicyDTO.Request ann = annCaptor.getValue();
        assertEquals(PolicyDocumentType.ANNOUNCEMENT, ann.getDocumentType());
        assertEquals("CHẤM CÔNG", ann.getCategory());
        assertEquals(PolicyVisibility.PUBLIC, ann.getVisibility());
        assertTrue(ann.getContent().contains("10"));
        assertTrue(ann.getContent().contains("15"));
        assertTrue(ann.getContent().contains("Quy chế mới về thời gian làm việc"));
    }

    @Test
    @DisplayName("2. updateMetadata ném RESOURCE_NOT_FOUND khi sourcePolicyId không tồn tại")
    void updateMetadataThrowsWhenSourcePolicyNotFound() {
        SystemMetadata item = SystemMetadata.builder()
                .id(10L)
                .configGroup("ATTENDANCE_RULES")
                .configKey("attendance_grace_period_late_minutes")
                .configValue("10")
                .dataType("NUMBER")
                .build();
        when(metadataRepository.findByConfigKey("attendance_grace_period_late_minutes")).thenReturn(Optional.of(item));
        when(policyRepository.findById(999L)).thenReturn(Optional.empty());

        SystemMetadataDTO.UpdateRequest req = SystemMetadataDTO.UpdateRequest.builder()
                .configKey("attendance_grace_period_late_minutes")
                .configValue("15")
                .sourcePolicyId(999L)
                .build();

        AppException ex = assertThrows(AppException.class, () -> service.updateMetadata(req));
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, ex.getErrorCode());
        verify(metadataRepository, never()).save(any());
    }

    @Test
    @DisplayName("3. updateConfigValue(4 tham số) ghi AuditLog SYNC_METADATA_FROM_POLICY kèm sourcePolicyId/Title")
    void updateConfigValueFromPolicyRecordsAuditLog() {
        SystemMetadata item = SystemMetadata.builder()
                .id(11L)
                .configGroup("ATTENDANCE_RULES")
                .configKey("attendance_standard_work_hours_per_day")
                .configName("Số giờ làm việc chuẩn mỗi ngày")
                .configValue("8.0")
                .dataType("NUMBER")
                .build();
        when(metadataRepository.findByConfigKey("attendance_standard_work_hours_per_day")).thenReturn(Optional.of(item));
        when(metadataRepository.save(any(SystemMetadata.class))).thenAnswer(inv -> inv.getArgument(0));

        service.updateConfigValue("attendance_standard_work_hours_per_day", "7.5", 5L, "Quy chế mới về thời gian làm việc");

        assertEquals("7.5", item.getConfigValue());
        verify(auditLogService).record(
                eq("SYNC_METADATA_FROM_POLICY"),
                eq("system_metadata"),
                eq(11L),
                eq(actor),
                contains("\"oldValue\":\"8.0\""),
                contains("\"sourcePolicyId\":5"));
    }
}
