package com.attendance.module.attendance.verification;

import com.attendance.enums.FaceVerificationJobStatus;
import com.attendance.module.system.service.FileStorageService;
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
import java.util.List;
import java.util.Objects;

/**
 * Mắt xích #10: CHỈ dọn dẹp 2 frame phụ dư thừa trên MinIO sau thời gian lưu giữ,
 * luôn giữ lại best_frame_key (và giữ toàn bộ 3 frame với các job lỗi/spoof chưa hết hạn).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FrameCleanupJob {

    private final FaceVerificationJobRepository jobRepository;
    private final FileStorageService fileStorageService;
    private final ObjectMapper objectMapper;

    @Value("${attendance.ai.verify.frame-retention-days:7}")
    private int retentionDays = 7;

    @Scheduled(cron = "0 15 * * * *")
    @Transactional
    public void cleanupRedundantFrames() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(Math.max(1, retentionDays));
        List<FaceVerificationJob> candidates = jobRepository.findCleanupCandidates(
                List.of(FaceVerificationJobStatus.APPLIED, FaceVerificationJobStatus.MANUALLY_OVERRIDDEN),
                cutoff,
                PageRequest.of(0, 100));

        for (FaceVerificationJob job : candidates) {
            try {
                List<String> keys = objectMapper.readValue(job.getFrameKeysJson(), new TypeReference<>() {});
                String bestKey = job.getBestFrameKey();
                for (String key : keys) {
                    if (key != null && !Objects.equals(key, bestKey)) {
                        fileStorageService.deleteObjectByKey(key);
                    }
                }
                job.setFramesCleaned(true);
                jobRepository.save(job);
            } catch (Exception ex) {
                log.warn("Failed cleaning frames for job={}: {}", job.getJobUuid(), ex.getMessage());
            }
        }
    }
}
