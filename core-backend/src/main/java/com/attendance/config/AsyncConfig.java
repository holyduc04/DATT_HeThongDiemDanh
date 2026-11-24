package com.attendance.config;

import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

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

    /**
     * Java 21 Virtual Threads cho tác vụ song song I/O-bound của Chatbot.
     * [CONTEXT_PROPAGATION] Tự động truyền conversationId từ thread cha sang Virtual Thread con (~0ms overhead)
     * và dọn sạch trong finally -> đảm bảo mọi nhánh song song đọc đúng shared RAM state của cuộc hội thoại.
     */
    @Bean(name = "chatbotParallelExecutor")
    public Executor chatbotParallelExecutor(@Autowired(required = false) ConversationEntityMemory entityMemory) {
        Executor virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();
        if (entityMemory == null) {
            return virtualExecutor;
        }
        return command -> {
            String inheritedConversationId = entityMemory.currentConversationId();
            virtualExecutor.execute(() -> {
                entityMemory.useConversation(inheritedConversationId);
                try {
                    command.run();
                } finally {
                    entityMemory.useConversation(null);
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
}
