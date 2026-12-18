package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationDeliveryStatus;
import com.attendance.enums.FaceVerificationJobStatus;
import com.attendance.enums.FaceVerificationMessageDirection;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

/**
 * Mắt xích #5: Consumer nhẹ đọc verify.result.q, lưu bền vững INBOX_RESULT (idempotent theo message_id)
 * và cập nhật trạng thái verify trên face_verification_jobs (KHÔNG ghi attendances).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResultInboxConsumer {

    private final FaceVerificationJobRepository jobRepository;
    private final FaceVerificationMessageRepository messageRepository;
    private final VerificationNotifier notifier;
    private final AttendanceApplyJob attendanceApplyJob;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Value("${attendance.ai.queue.result:verify.result.q}")
    private String resultQueueName = "verify.result.q";

    @ConditionalOnProperty(name = "attendance.ai.verify-async-enabled", havingValue = "true")
    @RabbitListener(
            queues = "${attendance.ai.queue.result:verify.result.q}",
            concurrency = "${attendance.ai.result-consumer-concurrency:1-2}"
    )
    public void onResultMessage(Message amqpMessage, Channel channel) throws Exception {
        long inboxStartedNanos = System.nanoTime();
        long tag = amqpMessage.getMessageProperties().getDeliveryTag();
        Object publishedAtHeader = amqpMessage.getMessageProperties().getHeaders().get("x-published-at-ms");
        long resultQueueMs = publishedAtHeader instanceof Number publishedAt
                ? Math.max(0, System.currentTimeMillis() - publishedAt.longValue()) : -1;
        String rawJson = new String(amqpMessage.getBody(), StandardCharsets.UTF_8);
        try {
            VerificationDtos.VerificationResultPayload payload =
                    objectMapper.readValue(rawJson, VerificationDtos.VerificationResultPayload.class);
            Boolean readyToApply = new TransactionTemplate(transactionManager)
                    .execute(status -> processResultPayload(payload, rawJson));
            long inboxCommitMs = (System.nanoTime() - inboxStartedNanos) / 1_000_000;
            long applyMs = -1;
            if (Boolean.TRUE.equals(readyToApply)) {
                try {
                    long applyStartedNanos = System.nanoTime();
                    attendanceApplyJob.applySingleJobInTransaction(payload.jobUuid());
                    applyMs = (System.nanoTime() - applyStartedNanos) / 1_000_000;
                } catch (Exception applyEx) {
                    log.warn("Immediate apply deferred to scheduler for job={}: {}",
                            payload.jobUuid(), applyEx.getMessage());
                }
            }
            log.info("[PIPELINE_TIMING] job={} stage=result_inbox result_queue_ms={} inbox_commit_ms={} immediate_apply_ms={} ready_to_apply={}",
                    payload.jobUuid(), resultQueueMs, inboxCommitMs, applyMs, Boolean.TRUE.equals(readyToApply));
            channel.basicAck(tag, false);
        } catch (Exception ex) {
            log.error("Failed processing result message: {}", ex.getMessage(), ex);
            channel.basicNack(tag, false, false);
        }
    }

    @Transactional
    public boolean processResultPayload(VerificationDtos.VerificationResultPayload payload, String rawJson) {
        if (payload == null || payload.jobUuid() == null || payload.messageId() == null) {
            log.warn("Ignoring malformed verification result payload");
            return false;
        }
        if (messageRepository.existsByMessageId(payload.messageId())) {
            log.debug("Duplicate result messageId={} ignored idempotently", payload.messageId());
            return false;
        }

        FaceVerificationJob job = jobRepository.findByJobUuidForUpdate(payload.jobUuid()).orElse(null);
        if (job == null) {
            log.warn("Result arrived for unknown jobUuid={}", payload.jobUuid());
            return false;
        }

        messageRepository.save(FaceVerificationMessage.builder()
                .messageId(payload.messageId())
                .jobId(job.getId())
                .direction(FaceVerificationMessageDirection.INBOX_RESULT)
                .queueName(resultQueueName)
                .deliveryStatus(FaceVerificationDeliveryStatus.ACKED)
                .attemptNo(job.getRetryCount() + 1)
                .payloadJson(rawJson != null ? rawJson : "{}")
                .processedAt(LocalDateTime.now())
                .build());

        // Chốt bất biến: không ghi đè job đã APPLIED hoặc MANUALLY_OVERRIDDEN
        if (job.getStatus() == FaceVerificationJobStatus.APPLIED
                || job.getStatus() == FaceVerificationJobStatus.MANUALLY_OVERRIDDEN) {
            return false;
        }

        String code = payload.resultCode() != null ? payload.resultCode().toUpperCase() : "AI_ERROR";
        job.setWorkerId(payload.workerId());
        job.setVerifyResultCode(code);
        job.setResultPayloadJson(rawJson);
        job.setBestFrameKey(payload.bestFrameKey());
        job.setCompletedAt(LocalDateTime.now());
        job.setErrorMessage(payload.errorMessage());

        boolean notifyImmediate = false;
        boolean matched = false;
        switch (code) {
            case "MATCH" -> {
                job.setStatus(FaceVerificationJobStatus.VERIFIED_MATCH);
                matched = true;
            }
            case "SPOOF", "SPOOF_SUSPECTED" -> {
                job.setVerifyResultCode("SPOOF");
                job.setStatus(FaceVerificationJobStatus.SPOOF_REJECTED);
                notifyImmediate = true;
            }
            case "AI_ERROR", "INVALID_INPUT" -> {
                job.setStatus(FaceVerificationJobStatus.FAILED_SYSTEM);
                notifyImmediate = true;
            }
            default -> {
                job.setStatus(FaceVerificationJobStatus.FAILED_VERIFY);
                notifyImmediate = true;
            }
        }

        FaceVerificationJob saved = jobRepository.save(job);
        if (notifyImmediate) {
            notifyAfterCommit(saved);
        }
        return matched;
    }

    private void notifyAfterCommit(FaceVerificationJob saved) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notifier.notifyUser(saved, null);
                }
            });
        } else {
            notifier.notifyUser(saved, null);
        }
    }
}
