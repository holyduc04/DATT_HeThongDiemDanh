package com.attendance.module.attendance.verification;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.AttendanceVerifyMethod;
import com.attendance.enums.FaceVerificationJobStatus;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Mắt xích #6: Scheduled Batch Job gom lô các job VERIFIED_MATCH sắp theo captured_at ASC,
 * gọi AttendanceService ghi attendances + attendance_logs theo đúng giờ bấm nút ban đầu,
 * rồi chuyển sang APPLIED và gọi VerificationNotifier.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceApplyJob {

    private final FaceVerificationJobRepository jobRepository;
    private final UserRepository userRepository;
    private final AttendanceService attendanceService;
    private final FileStorageService fileStorageService;
    private final VerificationNotifier notifier;
    private final PlatformTransactionManager transactionManager;

    @Scheduled(fixedDelay = 1500)
    public void applyBatch() {
        List<FaceVerificationJob> batch = jobRepository.findTop50ByStatusOrderByCapturedAtAsc(
                FaceVerificationJobStatus.VERIFIED_MATCH);
        if (batch.isEmpty()) {
            return;
        }
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        for (FaceVerificationJob candidate : batch) {
            tx.executeWithoutResult(status -> applySingleJob(candidate.getJobUuid()));
        }
    }

    public void applySingleJobInTransaction(String jobUuid) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> applySingleJob(jobUuid));
    }

    public void applySingleJob(String jobUuid) {
        long applyStartedNanos = System.nanoTime();
        FaceVerificationJob job = jobRepository.findByJobUuidForUpdate(jobUuid).orElse(null);
        if (job == null || job.getStatus() != FaceVerificationJobStatus.VERIFIED_MATCH) {
            return;
        }
        try {
            User user = userRepository.findById(job.getUserId()).orElse(null);
            if (user == null) {
                job.setStatus(FaceVerificationJobStatus.FAILED_SYSTEM);
                job.setErrorMessage("Không tìm thấy nhân viên để ghi công.");
                jobRepository.save(job);
                notifier.notifyUser(job, null);
                return;
            }

            String snapshotUrl = fileStorageService.buildObjectUrl(job.getBestFrameKey());
            AttendanceService.AttendanceApplyResult applied;
            if (job.getEventType() == AttendanceLogEventType.CHECK_OUT) {
                applied = attendanceService.saveCheckOutAt(
                        user,
                        job.getShiftId(),
                        job.getCapturedAt(),
                        job.getLatitude(),
                        job.getLongitude(),
                        snapshotUrl,
                        AttendanceVerifyMethod.FACE_GPS,
                        null);
            } else {
                applied = attendanceService.saveCheckInAt(
                        user,
                        job.getShiftId(),
                        job.getCapturedAt(),
                        job.getLatitude(),
                        job.getLongitude(),
                        snapshotUrl,
                        AttendanceVerifyMethod.FACE_GPS,
                        null);
            }

            job.setAttendanceId(applied.attendance().getId());
            if (applied.attendanceLog() != null) {
                job.setAttendanceLogId(applied.attendanceLog().getId());
            }
            LocalDateTime appliedAt = LocalDateTime.now();
            long resultToApplyMs = job.getCompletedAt() == null ? -1
                    : Duration.between(job.getCompletedAt(), appliedAt).toMillis();
            job.setAppliedAt(appliedAt);
            job.setStatus(FaceVerificationJobStatus.APPLIED);
            FaceVerificationJob saved = jobRepository.save(job);
            notifier.notifyUser(saved, applied.attendance().getWorkedMinutes());
            long applyMs = (System.nanoTime() - applyStartedNanos) / 1_000_000;
            long endToEndMs = job.getCapturedAt() == null ? -1
                    : Duration.between(job.getCapturedAt(), LocalDateTime.now()).toMillis();
            log.info("[PIPELINE_TIMING] job={} stage=attendance_apply apply_ms={} result_to_apply_ms={} capture_to_apply_ms={} result=APPLIED",
                    jobUuid, applyMs, resultToApplyMs, endToEndMs);
        } catch (AppException bizEx) {
            log.warn("AttendanceApplyJob business failure for job={}: {}", jobUuid, bizEx.getMessage());
            job.setStatus(FaceVerificationJobStatus.FAILED_SYSTEM);
            job.setErrorMessage(bizEx.getMessage());
            FaceVerificationJob saved = jobRepository.save(job);
            notifier.notifyUser(saved, null);
        } catch (Exception ex) {
            log.error("AttendanceApplyJob system error for job={}: {}", jobUuid, ex.getMessage(), ex);
            job.setStatus(FaceVerificationJobStatus.FAILED_SYSTEM);
            job.setErrorMessage("Lỗi ghi bảng công: " + ex.getMessage());
            FaceVerificationJob saved = jobRepository.save(job);
            notifier.notifyUser(saved, null);
        }
    }
}
