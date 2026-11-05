package com.attendance.module.system.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PolicyServiceTest {

    private final PolicyRepository policyRepository = mock(PolicyRepository.class);
    private final PermissionRepository permissionRepository = mock(PermissionRepository.class);
    private final DepartmentRepository departmentRepository = mock(DepartmentRepository.class);
    private final AuthenticatedUserService authenticatedUserService = mock(AuthenticatedUserService.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final FileStorageService fileStorageService = mock(FileStorageService.class);
    private final com.attendance.module.chatbot.service.DocumentParserService documentParserService = mock(com.attendance.module.chatbot.service.DocumentParserService.class);
    private final com.attendance.module.chatbot.service.PolicyEmbeddingService policyEmbeddingService = mock(com.attendance.module.chatbot.service.PolicyEmbeddingService.class);
    private final com.attendance.module.system.service.SystemMetadataService systemMetadataService = mock(com.attendance.module.system.service.SystemMetadataService.class);
    private final PolicyService policyService = new PolicyService(policyRepository, permissionRepository,
            departmentRepository, authenticatedUserService, auditLogService, fileStorageService, documentParserService, policyEmbeddingService, systemMetadataService);

    @AfterEach
    void clearSecurityContext() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void listVisibleOnlyReturnsPublicAndPermissionAndDepartmentScopedPrivatePolicies() {
        Department department = new Department();
        department.setId(12L);
        User actor = new User();
        actor.setDepartmentEntity(department);
        when(authenticatedUserService.getCurrentUser()).thenReturn(actor);

        Permission requiredPermission = new Permission();
        requiredPermission.setCode("payroll:read_all");
        Policy publicPolicy = policy(1L, PolicyVisibility.PUBLIC, null, null);
        Policy matchingPrivatePolicy = policy(2L, PolicyVisibility.PRIVATE, requiredPermission, department);
        Policy otherPermissionPolicy = policy(3L, PolicyVisibility.PRIVATE, permission("system:config"), department);
        Department otherDepartment = new Department();
        otherDepartment.setId(99L);
        Policy otherDepartmentPolicy = policy(4L, PolicyVisibility.PRIVATE, requiredPermission, otherDepartment);
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc())
                .thenReturn(List.of(publicPolicy, matchingPrivatePolicy, otherPermissionPolicy, otherDepartmentPolicy));

        var authentication = new UsernamePasswordAuthenticationToken(actor, null,
                List.of(new SimpleGrantedAuthority("policy:read"), new SimpleGrantedAuthority("payroll:read_all")));
        var visible = policyService.listVisible(authentication);

        assertEquals(List.of(1L, 2L), visible.stream().map(item -> item.getId()).toList());
        assertNull(visible.get(1).getRequiredPermission());
    }

    @Test
    void policyManagersCanSeePrivatePoliciesAcrossDepartmentsAndReadTheirAccessRules() {
        Department department = new Department();
        department.setId(12L);
        User actor = new User();
        actor.setDepartmentEntity(department);
        when(authenticatedUserService.getCurrentUser()).thenReturn(actor);
        Policy privatePolicy = policy(7L, PolicyVisibility.PRIVATE, permission("payroll:read_all"),
                department(99L));
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(privatePolicy));

        var authentication = new UsernamePasswordAuthenticationToken(actor, null,
                List.of(new SimpleGrantedAuthority("policy:read"), new SimpleGrantedAuthority("policy:manage")));
        var visible = policyService.listVisible(authentication);

        assertEquals(1, visible.size());
        assertEquals("payroll:read_all", visible.get(0).getRequiredPermission());
        assertEquals(99L, visible.get(0).getDepartmentId());
    }

    private Policy policy(Long id, PolicyVisibility visibility, Permission requiredPermission, Department department) {
        return Policy.builder()
                .id(id)
                .title("Policy " + id)
                .category("HR")
                .content("Content")
                .visibility(visibility)
                .requiredPermission(requiredPermission)
                .department(department)
                .isActive(true)
                .build();
    }

    private Permission permission(String code) {
        Permission permission = new Permission();
        permission.setCode(code);
        return permission;
    }

    private Department department(Long id) {
        Department department = new Department();
        department.setId(id);
        return department;
    }

    @Test
    void uploadDocumentSuccessfullyExtractsText() throws Exception {
        User user = new User();
        user.setId(1L);
        when(authenticatedUserService.getCurrentUser()).thenReturn(user);

        org.springframework.web.multipart.MultipartFile file = mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getOriginalFilename()).thenReturn("QuyChe2026.pdf");
        when(file.getBytes()).thenReturn("sample pdf content".getBytes());
        when(fileStorageService.uploadFile(any(), anyString(), anyLong())).thenReturn("http://localhost:9000/attendance/QuyChe2026.pdf");
        when(documentParserService.extractText(any(), anyString())).thenReturn("Điều 1. Phạm vi áp dụng...");
        when(documentParserService.extractParameters(any())).thenReturn(new com.attendance.module.chatbot.service.DocumentParserService.ExtractedParameters("CHẤM CÔNG", 10, 100000L, 8.0, 1.5));

        PolicyDTO.DocumentUploadResponse res = policyService.uploadDocument(file);

        org.junit.jupiter.api.Assertions.assertNotNull(res);
        org.junit.jupiter.api.Assertions.assertEquals("http://localhost:9000/attendance/QuyChe2026.pdf", res.getFileUrl());
        org.junit.jupiter.api.Assertions.assertEquals("QuyChe2026.pdf", res.getFileName());
        org.junit.jupiter.api.Assertions.assertEquals("PDF", res.getFileType());
        org.junit.jupiter.api.Assertions.assertEquals("Điều 1. Phạm vi áp dụng...", res.getExtractedText());
    }

    @Test
    void createPolicyWithSyncOperationalParametersUpdatesSystemMetadata() {
        User actor = new User();
        actor.setId(1L);
        when(authenticatedUserService.getCurrentUser()).thenReturn(actor);
        when(policyRepository.save(any(Policy.class))).thenAnswer(invocation -> {
            Policy p = invocation.getArgument(0);
            p.setId(10L);
            return p;
        });

        PolicyDTO.Request request = new PolicyDTO.Request();
        request.setTitle("Quy chế 2026");
        request.setCategory("CHẤM CÔNG");
        request.setContent("Nội dung quy chế...");
        request.setVisibility(PolicyVisibility.PUBLIC);
        request.setSyncOperationalParameters(true);
        request.setGracePeriodMinutes(10);
        request.setPenaltyAmount(100000L);
        request.setStandardWorkHours(8.0);
        request.setOtRateNormal(1.5);

        PolicyDTO.Response response = policyService.create(request);

        org.junit.jupiter.api.Assertions.assertNotNull(response);
        org.mockito.Mockito.verify(systemMetadataService).updateConfigValue("attendance_grace_period_late_minutes", "10");
        org.mockito.Mockito.verify(systemMetadataService).updateConfigValue("attendance_penalty_per_incident", "100000");
        org.mockito.Mockito.verify(systemMetadataService).updateConfigValue("attendance_standard_work_hours_per_day", "8.0");
        org.mockito.Mockito.verify(systemMetadataService).updateConfigValue("payroll_ot_rate_normal", "1.5");
    }

}
