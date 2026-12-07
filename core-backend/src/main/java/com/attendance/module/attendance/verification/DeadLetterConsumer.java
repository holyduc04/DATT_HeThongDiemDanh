package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationDeliveryStatus;
import com.attendance.enums.FaceVerificationJobStatus;
import com.attendance.enums.FaceVerificationMessageDirection;
import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.UUID;

/**
 * Mắt xích #8: Đọc verify.dlq.q, lưu bền vững bản ghi DEAD_LETTER và đánh dấu job FAILED_SYSTEM.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeadLetterConsumer {

    private final FaceVerificationJobRepository jobRepository;
    private final FaceVerificationMessageRepository messageRepository;
    private final VerificationNotifier notifier;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Value("${attendance.ai.queue.dlq:verify.dlq.q}")
    private String dlqQueueName = "verify.dlq.q";

    @ConditionalOnProperty(name = "attendance.ai.verify-async-enabled", havingValue = "true")
    @RabbitListener(queues = "${attendance.ai.queue.dlq:verify.dlq.q}")
    public void onDeadLetter(Message message, Channel channel) throws Exception {
        long tag = message.getMessageProperties().getDeliveryTag();
        String rawJson = new String(message.getBody(), StandardCharsets.UTF_8);
        try {
            new TransactionTemplate(transactionManager)
                    .executeWithoutResult(status -> handleDeadLetter(rawJson, "Delivered to DLQ"));
            channel.basicAck(tag, false);
        } catch (Exception ex) {
            log.error("Failed handling DLQ message: {}", ex.getMessage(), ex);
            channel.basicAck(tag, false);
        }
    }

    @Transactional
    public void handleDeadLetter(String rawJson, String errorDetail) {
        if (rawJson == null || rawJson.isBlank()) {
            return;
        }
        String jobUuid = null;
        try {
            JsonNode node = objectMapper.readTree(rawJson);
            if (node.hasNonNull("jobUuid")) {
                jobUuid = node.get("jobUuid").asText();
            }
        } catch (Exception ignored) {
            return;
        }
        if (jobUuid == null || jobUuid.isBlank()) {
            return;
        }

        FaceVerificationJob job = jobRepository.findByJobUuidForUpdate(jobUuid).orElse(null);
        if (job == null) {
            return;
        }

        messageRepository.save(FaceVerificationMessage.builder()
                .messageId("dlq-" + UUID.randomUUID())
                .jobId(job.getId())
                .direction(FaceVerificationMessageDirection.DEAD_LETTER)
                .queueName(dlqQueueName)
                .deliveryStatus(FaceVerificationDeliveryStatus.FAILED)
                .attemptNo(job.getRetryCount() + 1)
                .payloadJson(rawJson)
                .errorDetail(errorDetail)
                .processedAt(LocalDateTime.now())
                .build());

        if (job.getStatus() == FaceVerificationJobStatus.APPLIED
                || job.getStatus() == FaceVerificationJobStatus.MANUALLY_OVERRIDDEN) {
            return;
        }

        job.setStatus(FaceVerificationJobStatus.FAILED_SYSTEM);
        job.setVerifyResultCode("AI_ERROR");
        job.setErrorMessage("Xác thực khuôn mặt gặp sự cố hàng đợi (DLQ). Vui lòng liên hệ Quản trị viên.");
        job.setCompletedAt(LocalDateTime.now());
        FaceVerificationJob saved = jobRepository.save(job);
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
