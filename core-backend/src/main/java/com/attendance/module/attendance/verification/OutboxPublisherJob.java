package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationDeliveryStatus;
import com.attendance.enums.FaceVerificationJobStatus;
import com.attendance.enums.FaceVerificationMessageDirection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Mắt xích #3: CHỈ đọc outbox PENDING và đẩy message vào verify.request.q (tuần tự hóa để không đẩy trùng).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisherJob {

    private final FaceVerificationMessageRepository messageRepository;
    private final FaceVerificationJobRepository jobRepository;
    private final VerificationNotifier notifier;
    private final PlatformTransactionManager transactionManager;
    private final ReentrantLock publishLock = new ReentrantLock();
    private final AtomicBoolean pendingTrigger = new AtomicBoolean(false);

    @Autowired(required = false)
    private RabbitTemplate rabbitTemplate;

    @Value("${attendance.ai.verify-async-enabled:false}")
    private boolean verifyAsyncEnabled = false;

    @Value("${attendance.ai.queue.request:verify.request.q}")
    private String requestQueueName = "verify.request.q";

    @Value("${attendance.ai.verify.max-publish-attempts:5}")
    private int maxPublishAttempts = 5;

    @Scheduled(fixedDelay = 3000)
    public void scheduledFlush() {
        if (!verifyAsyncEnabled) {
            return;
        }
        publishPendingMessages();
    }

    public void publishPendingMessages() {
        if (rabbitTemplate == null) {
            return;
        }
        pendingTrigger.set(true);
        if (!publishLock.tryLock()) {
            return;
        }
        try {
            while (pendingTrigger.getAndSet(false)) {
                // PROPAGATION_REQUIRES_NEW: tránh bám ThreadLocal của TX đã commit khi gọi từ afterCommit()
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                tx.executeWithoutResult(status -> flushPendingInsideTransaction());
            }
        } finally {
            publishLock.unlock();
            if (pendingTrigger.get() && publishLock.tryLock()) {
                try {
                    while (pendingTrigger.getAndSet(false)) {
                        TransactionTemplate tx = new TransactionTemplate(transactionManager);
                        tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                        tx.executeWithoutResult(status -> flushPendingInsideTransaction());
                    }
                } finally {
                    publishLock.unlock();
                }
            }
        }
    }

    private void flushPendingInsideTransaction() {
        List<FaceVerificationMessage> pending = messageRepository.findByDirectionAndDeliveryStatusOrderByCreatedAtAsc(
                FaceVerificationMessageDirection.OUTBOX_REQUEST,
                FaceVerificationDeliveryStatus.PENDING,
                PageRequest.of(0, 100));
        for (FaceVerificationMessage msg : pending) {
            publishSingle(msg);
        }
        if (pending.size() >= 100) {
            pendingTrigger.set(true);
        }
    }

    private void publishSingle(FaceVerificationMessage msg) {
        FaceVerificationJob job = jobRepository.findById(msg.getJobId()).orElse(null);
        if (job == null) {
            msg.setDeliveryStatus(FaceVerificationDeliveryStatus.FAILED);
            msg.setErrorDetail("Job not found");
            messageRepository.save(msg);
            return;
        }
        try {
            byte[] body = msg.getPayloadJson().getBytes(StandardCharsets.UTF_8);
            long publishStartedNanos = System.nanoTime();
            rabbitTemplate.send("", requestQueueName,
                    org.springframework.amqp.core.MessageBuilder.withBody(body)
                            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                            .setContentType("application/json")
                            .setMessageId(msg.getMessageId())
                            .setCorrelationId(job.getJobUuid())
                            .setTimestamp(new Date())
                            .setHeader("x-published-at-ms", System.currentTimeMillis())
                            .build());
            long brokerPublishMs = (System.nanoTime() - publishStartedNanos) / 1_000_000;

            LocalDateTime now = LocalDateTime.now();
            msg.setDeliveryStatus(FaceVerificationDeliveryStatus.PUBLISHED);
            msg.setProcessedAt(now);
            messageRepository.save(msg);

            job.setPublishAttempts(job.getPublishAttempts() + 1);
            job.setPublishedAt(now);
            if (job.getStatus() == FaceVerificationJobStatus.PENDING_PUBLISH) {
                job.setStatus(FaceVerificationJobStatus.QUEUED);
            }
            jobRepository.save(job);
            long outboxWaitMs = msg.getCreatedAt() == null ? -1
                    : Duration.between(msg.getCreatedAt(), now).toMillis();
            log.info("[PIPELINE_TIMING] job={} stage=outbox outbox_wait_ms={} broker_publish_ms={} attempt={}",
                    job.getJobUuid(), outboxWaitMs, brokerPublishMs, msg.getAttemptNo());
        } catch (Exception ex) {
            int attempts = job.getPublishAttempts() + 1;
            job.setPublishAttempts(attempts);
            if (attempts >= maxPublishAttempts) {
                msg.setDeliveryStatus(FaceVerificationDeliveryStatus.FAILED);
                msg.setErrorDetail(truncate(ex.getMessage(), 450));
                messageRepository.save(msg);

                job.setStatus(FaceVerificationJobStatus.FAILED_SYSTEM);
                job.setVerifyResultCode("BROKER_ERROR");
                job.setErrorMessage("Không thể đẩy yêu cầu vào hàng đợi xác thực.");
                jobRepository.save(job);
                notifier.notifyUser(job, null);
            } else {
                jobRepository.save(job);
            }
            log.warn("Outbox publish failed for job={} attempt={}: {}", job.getJobUuid(), attempts, ex.getMessage());
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
