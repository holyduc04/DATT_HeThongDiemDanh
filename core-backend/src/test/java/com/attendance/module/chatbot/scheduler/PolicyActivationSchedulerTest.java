package com.attendance.module.chatbot.scheduler;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.PolicyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PolicyActivationSchedulerTest {

    @Mock
    private PolicyKnowledgeChunkRepository chunkRepository;

    @Mock
    private PolicyEmbeddingService embeddingService;

    @Mock
    private PolicyService policyService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private PolicyActivationScheduler scheduler;

    private Policy testPolicy;
    private PolicyKnowledgeChunk testChunk;
    private User adminUser;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@company.com");

        testPolicy = new Policy();
        testPolicy.setId(5L);
        testPolicy.setTitle("Quy chế làm việc mới 2026");
        testPolicy.setContent("Điều 4: Phạt đi muộn 100.000 VNĐ.");
        testPolicy.setEffectiveFrom(LocalDate.now());
        testPolicy.setCreatedBy(adminUser);

        testChunk = new PolicyKnowledgeChunk();
        testChunk.setId(101L);
        testChunk.setPolicy(testPolicy);
        testChunk.setLifecycleStage("STAGING");
    }

    @Test
    @DisplayName("activatePendingPolicies should promote staging chunks and sync operational parameters")
    void testActivatePendingPolicies_Success() {
        when(chunkRepository.findPendingActivationChunks(eq("STAGING"), any(LocalDate.class)))
                .thenReturn(List.of(testChunk));
        when(embeddingService.promotePolicyToActive(testPolicy)).thenReturn(1);

        int count = scheduler.activatePendingPolicies();

        assertEquals(1, count);
        verify(embeddingService, times(1)).promotePolicyToActive(testPolicy);
        verify(policyService, times(1)).syncOperationalParametersFromContent(testPolicy.getContent());
        verify(policyService, times(1)).syncOvertimePoliciesFromPolicyContent(testPolicy, testPolicy.getCreatedBy());
        verify(auditLogService, times(1)).record(eq("ACTIVATE_POLICY_EFFECTIVE_DATE"), eq("Policy"), eq(5L), eq(adminUser), isNull(), any(String.class));
    }

    @Test
    @DisplayName("activatePendingPolicies should return 0 if no staging chunks match effective date")
    void testActivatePendingPolicies_Empty() {
        when(chunkRepository.findPendingActivationChunks(eq("STAGING"), any(LocalDate.class)))
                .thenReturn(Collections.emptyList());

        int count = scheduler.activatePendingPolicies();

        assertEquals(0, count);
        verifyNoInteractions(embeddingService);
        verifyNoInteractions(policyService);
    }

    @Test
    @DisplayName("onApplicationStartup (Catch-up Reconciliation) triggers activation")
    void testOnApplicationStartup() {
        when(chunkRepository.findPendingActivationChunks(eq("STAGING"), any(LocalDate.class)))
                .thenReturn(Collections.emptyList());

        scheduler.onApplicationStartup();

        verify(chunkRepository, times(1)).findPendingActivationChunks(eq("STAGING"), any(LocalDate.class));
    }
}
