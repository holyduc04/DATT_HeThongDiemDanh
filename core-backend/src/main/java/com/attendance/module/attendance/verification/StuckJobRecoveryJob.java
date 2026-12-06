package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationDeliveryStatus;
import com.attendance.enums.FaceVerificationJobStatus;
import com.attendance.enums.FaceVerificationMessageDirection;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mắt xích #9: CHỈ quét các job QUEUED/PROCESSING quá hạn timeout,
 * tự tạo Outbox mới nếu retry_count < maxRetries, ngược lại đánh dấu FAILED_SYSTEM.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StuckJobRecoveryJob {

    private final FaceVerificationJobRepository jobRepository;
    private final FaceVerificationMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final VerificationNotifier notifier;
    private final ObjectMapper objectMapper;

    @Value("${attendance.ai.verify.stuck-timeout-seconds:60}")
    private long stuckTimeoutSeconds = 60;

    @Value("${attendance.ai.verify.max-retries:3}")
    private int maxRetries = 3;

    @Value("${attendance.ai.queue.request:verify.request.q}")
    private String requestQueueName = "verify.request.q";

    @Scheduled(fixedDelay = 30000)
    @Transactional
    public void recoverStuckJobs() {
        LocalDateTime cutoff = LocalDateTime.now().minusSeconds(stuckTimeoutSeconds);
        List<FaceVerificationJob> stuck = jobRepository.findStuckJobs(
                List.of(FaceVerificationJobStatus.QUEUED, FaceVerificationJobStatus.PROCESSING),
                cutoff,
                PageRequest.of(0, 50));

        for (FaceVerificationJob candidate : stuck) {
            FaceVerificationJob job = jobRepository.findByJobUuidForUpdate(candidate.getJobUuid()).orElse(null);
            if (job == null) {
                continue;
            }
            if (job.getStatus() != FaceVerificationJobStatus.QUEUED
                    && job.getStatus() != FaceVerificationJobStatus.PROCESSING) {
                continue;
            }

            if (job.getRetryCount() < maxRetries) {
                User user = userRepository.findById(job.getUserId()).orElse(null);
                if (user == null || user.getFaceEncoding() == null) {
                    markSystemFailed(job, "Thiếu hồ sơ khuôn mặt khi thử lại job quá hạn.");
                    continue;
                }
                int nextRetry = job.getRetryCount() + 1;
                try {
                    List<String> frameKeys = objectMapper.readValue(job.getFrameKeysJson(), new TypeReference<>() {});
                    List<Double> knownEncoding = objectMapper.readValue(user.getFaceEncoding(), new TypeReference<>() {});
                    String messageId = UUID.randomUUID().toString();
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("messageId", messageId);
                    payload.put("jobUuid", job.getJobUuid());
                    payload.put("userId", job.getUserId());
                    payload.put("eventType", job.getEventType().name());
                    payload.put("frameKeys", frameKeys);
                    payload.put("knownEncoding", knownEncoding);
                    payload.put("capturedAt", job.getCapturedAt().toString());

                    job.setRetryCount(nextRetry);
                    job.setStatus(FaceVerificationJobStatus.PENDING_PUBLISH);
                    jobRepository.save(job);

                    messageRepository.save(FaceVerificationMessage.builder()
                            .messageId(messageId)
                            .jobId(job.getId())
                            .direction(FaceVerificationMessageDirection.OUTBOX_REQUEST)
                            .queueName(requestQueueName)
                            .deliveryStatus(FaceVerificationDeliveryStatus.PENDING)
                            .attemptNo(nextRetry + 1)
                            .payloadJson(objectMapper.writeValueAsString(payload))
                            .build());
                    log.info("Scheduled retry {} for stuck verification job={}", nextRetry, job.getJobUuid());
                } catch (Exception ex) {
                    markSystemFailed(job, "Không thể xếp lại hàng đợi: " + ex.getMessage());
                }
            } else {
                markSystemFailed(job, "Quá thời gian xử lý xác thực khuôn mặt sau " + maxRetries + " lần thử.");
            }
        }
    }

    private void markSystemFailed(FaceVerificationJob job, String reason) {
        job.setStatus(FaceVerificationJobStatus.FAILED_SYSTEM);
        job.setVerifyResultCode("AI_TIMEOUT");
        job.setErrorMessage(reason);
        job.setCompletedAt(LocalDateTime.now());
        FaceVerificationJob saved = jobRepository.save(job);
        notifier.notifyUser(saved, null);
    }
}
