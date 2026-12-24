package com.attendance.module.system.recovery;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Bộ điều phối duy nhất chạy toàn bộ {@link RecoveryTask} trên thread nền sau khi ứng dụng mở port,
 * tránh chặn luồng khởi động chính và cô lập lỗi từng tác vụ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StartupRecoveryRunner {

    private final List<RecoveryTask> tasks;

    @EventListener(ApplicationReadyEvent.class)
    @Async("recoveryExecutor")
    public void runOnStartup() {
        runAll();
    }

    public void runAll() {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        long totalStart = System.currentTimeMillis();
        log.info("[STARTUP_RECOVERY] Bắt đầu chạy nền {} tác vụ phục hồi theo thứ tự @Order...", tasks.size());
        for (RecoveryTask task : tasks) {
            if (task == null) continue;
            long started = System.currentTimeMillis();
            try {
                task.recover();
                log.info("[STARTUP_RECOVERY] Hoàn tất [{}] trong {} ms",
                        task.taskName(), System.currentTimeMillis() - started);
            } catch (Exception ex) {
                log.error("[STARTUP_RECOVERY] Lỗi ở [{}] sau {} ms: {}",
                        task.taskName(), System.currentTimeMillis() - started, ex.getMessage(), ex);
            }
        }
        log.info("[STARTUP_RECOVERY] Hoàn tất toàn bộ {} tác vụ phục hồi trong {} ms.",
                tasks.size(), System.currentTimeMillis() - totalStart);
    }
}
