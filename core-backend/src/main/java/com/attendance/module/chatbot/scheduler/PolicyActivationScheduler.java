package com.attendance.module.chatbot.scheduler;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.recovery.RecoveryTask;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.PolicyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Scheduler tự động kích hoạt quy chế và đồng bộ tham số vận hành khi đến ngày hiệu lực.
 * Chạy theo cron 00:00 hằng ngày và chạy bù trên nền qua {@link RecoveryTask} nếu server bị tắt lúc 00:00.
 */
@Slf4j
@Component
@Order(40)
@RequiredArgsConstructor
public class PolicyActivationScheduler implements RecoveryTask {

    private final PolicyKnowledgeChunkRepository chunkRepository;
    private final PolicyEmbeddingService embeddingService;
    private final PolicyService policyService;
    private final AuditLogService auditLogService;

    @Override
    public String taskName() {
        return "policy-activation";
    }

    @Override
    public void recover() {
        activatePendingPolicies();
    }

    @Scheduled(cron = "${policy.activation.cron:0 0 0 * * *}")
    public void scheduleDailyActivation() {
        log.info("[POLICY_SCHEDULER] Bắt đầu quét kích hoạt quy chế định kỳ lúc 00:00...");
        activatePendingPolicies();
    }

    /**
     * Quét và kích hoạt tất cả các quy chế đang ở STAGING mà đã đến hạn (effectiveFrom <= TODAY).
     */
    @Transactional
    public int activatePendingPolicies() {
        LocalDate today = LocalDate.now();
        List<PolicyKnowledgeChunk> pendingChunks = chunkRepository.findPendingActivationChunks("STAGING", today);

        if (pendingChunks.isEmpty()) {
            log.info("[POLICY_SCHEDULER] Không có quy chế nào ở STAGING cần kích hoạt hôm nay ({})", today);
            return 0;
        }

        Map<Long, Policy> pendingPolicies = pendingChunks.stream()
                .map(PolicyKnowledgeChunk::getPolicy)
                .filter(p -> p != null && p.getId() != null)
                .collect(Collectors.toMap(Policy::getId, p -> p, (p1, p2) -> p1));

        log.info("[POLICY_SCHEDULER] Tìm thấy {} quy chế ở STAGING cần kích hoạt vào ngày {}",
                pendingPolicies.size(), today);

        int activatedCount = 0;
        for (Policy policy : pendingPolicies.values()) {
            try {
                log.info("[POLICY_SCHEDULER] Đang kích hoạt quy chế id={} ('{}') có hiệu lực từ {}",
                        policy.getId(), policy.getTitle(), policy.getEffectiveFrom());

                embeddingService.promotePolicyToActive(policy);
                policyService.syncOperationalParametersFromContent(policy.getContent());
                policyService.syncOvertimePoliciesFromPolicyContent(policy, policy.getCreatedBy());
                policyService.syncHolidayAnnouncement(policy);

                if (auditLogService != null) {
                    auditLogService.record("ACTIVATE_POLICY_EFFECTIVE_DATE", "Policy", policy.getId(),
                            policy.getCreatedBy(), null,
                            "Quy chế chính thức có hiệu lực và được chuyển sang ACTIVE vào ngày " + today);
                }

                activatedCount++;
            } catch (Exception e) {
                log.error("[POLICY_SCHEDULER] Lỗi khi kích hoạt quy chế id={}: {}", policy.getId(), e.getMessage(), e);
            }
        }

        log.info("[POLICY_SCHEDULER] Đã hoàn tất kích hoạt {} quy chế sang ACTIVE.", activatedCount);
        return activatedCount;
    }
}
