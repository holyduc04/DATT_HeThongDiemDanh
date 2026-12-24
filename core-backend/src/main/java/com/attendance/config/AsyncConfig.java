package com.attendance.config;

import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "snapshotExecutor")
    public Executor snapshotExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(50);
        executor.setQueueCapacity(2000);
        executor.setThreadNamePrefix("SnapshotAsync-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        executor.initialize();
        return executor;
    }

    @Bean(name = "recoveryExecutor")
    public Executor recoveryExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(16);
        executor.setThreadNamePrefix("StartupRecovery-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }

    /**
     * Java 21 Virtual Threads cho tác vụ song song I/O-bound của Chatbot.
     * [CONTEXT_PROPAGATION] Tự động truyền cả {@code conversationId} lẫn Spring {@link SecurityContext}
     * từ HTTP thread cha sang Virtual Thread con (~0ms overhead) và dọn sạch trong finally ->
     * đảm bảo mọi nhánh song song (kể cả DataScopeService / AuthenticatedUserService) đọc đúng người dùng đang đăng nhập.
     */
    @Bean(name = "chatbotParallelExecutor")
    public Executor chatbotParallelExecutor(@Autowired(required = false) ConversationEntityMemory entityMemory) {
        Executor virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();
        return command -> {
            String inheritedConversationId = entityMemory != null ? entityMemory.currentConversationId() : null;
            SecurityContext inheritedSecurityContext = SecurityContextHolder.getContext();
            virtualExecutor.execute(() -> {
                String previousConversationId = entityMemory != null ? entityMemory.currentConversationId() : null;
                if (entityMemory != null) {
                    entityMemory.useConversation(inheritedConversationId);
                }
                SecurityContext previousSecurityContext = SecurityContextHolder.getContext();
                if (inheritedSecurityContext != null && inheritedSecurityContext.getAuthentication() != null) {
                    SecurityContextHolder.setContext(inheritedSecurityContext);
                }
                try {
                    command.run();
                } finally {
                    if (entityMemory != null) {
                        entityMemory.useConversation(previousConversationId);
                    }
                    if (previousSecurityContext != null && previousSecurityContext.getAuthentication() != null) {
                        SecurityContextHolder.setContext(previousSecurityContext);
                    } else {
                        SecurityContextHolder.clearContext();
                    }
                }
            });
        };
    }

    /**
     * Thread pool bất đồng bộ chạy nền sau khi đã trả HTTP response cho user
     * (lưu ChatTurn, focus_json, Self-Learning Distillation, Implicit Feedback).
     */
    @Bean(name = "chatbotAsyncExecutor")
    public Executor chatbotAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("ChatbotAsync-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }

    /**
     * Thread pool bất đồng bộ cho tác vụ phân ca hành chính mặc định vào bảng {@code user_shift_schedules}.
     */
    @Bean(name = "scheduleAsyncExecutor")
    public Executor scheduleAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("ScheduleAsync-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
