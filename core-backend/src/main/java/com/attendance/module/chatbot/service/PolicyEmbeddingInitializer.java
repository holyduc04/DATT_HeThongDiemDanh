package com.attendance.module.chatbot.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PolicyEmbeddingInitializer implements ApplicationRunner {

    private final PolicyEmbeddingService policyEmbeddingService;

    @Value("${attendance.chatbot.embedding.auto-init:true}")
    private boolean autoInit;

    @Override
    public void run(ApplicationArguments args) {
        if (!autoInit) {
            log.info("Policy embedding auto-init is disabled.");
            return;
        }

        try {
            log.info("Checking policy embeddings auto-initialization...");
            int count = policyEmbeddingService.reindexAllPolicies();
            log.info("Policy embeddings auto-initialization complete. Total chunks indexed: {}", count);
        } catch (Exception e) {
            log.warn("Policy embedding auto-initialization could not complete (DB might not be initialized yet): {}",
                    e.getMessage());
        }
    }
}
