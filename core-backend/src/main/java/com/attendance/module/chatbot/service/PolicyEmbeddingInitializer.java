package com.attendance.module.chatbot.service;

import com.attendance.module.system.recovery.RecoveryTask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Đồng bộ bù vector embedding quy chế trên luồng nền khi khởi động (không chặn startup).
 * Chỉ reindex khi thiếu chunk hoặc lệch chiều vector.
 */
@Slf4j
@Component
@Order(60)
@RequiredArgsConstructor
public class PolicyEmbeddingInitializer implements RecoveryTask {

    private final PolicyEmbeddingService policyEmbeddingService;

    @Value("${attendance.chatbot.embedding.auto-init:true}")
    private boolean autoInit;

    @Override
    public String taskName() {
        return "policy-embedding-sync";
    }

    @Override
    public void recover() {
        if (!autoInit) {
            log.info("Policy embedding auto-init is disabled.");
            return;
        }
        int count = policyEmbeddingService.ensureActivePoliciesIndexed();
        log.info("Policy embedding startup sync complete. Active chunks ready: {}", count);
    }
}
