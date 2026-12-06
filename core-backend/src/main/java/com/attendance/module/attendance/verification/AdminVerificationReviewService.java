package com.attendance.module.attendance.verification;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.FileStorageService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Mắt xích #11: Xử lý nghiệp vụ Admin xem danh sách hàng đợi, Retry và Manual Approve/Reject.
 */
@Service
@RequiredArgsConstructor
public class AdminVerificationReviewService {

    private final FaceVerificationJobRepository jobRepository;
    private final FaceVerificationMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;
    private final AttendanceService attendanceService;
    private final TimesheetRequestGateService timesheetRequestGateService;
    private final FileStorageService fileStorageService;
    private final AuditLogService auditLogService;
    private final VerificationNotifier notifier;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private OutboxPublisherJob outboxPublisherJob;

    @Value("${attendance.ai.queue.request:verify.request.q}")
    private String requestQueueName = "verify.request.q";

    @Transactional(readOnly = true)
    public List<VerificationDtos.AdminVerificationJobDto> listJobs(
            List<FaceVerificationJobStatus> statuses,
            LocalDate workDate) {
        Set<Long> visibleUsers = new LinkedHashSet<>();
        visibleUsers.addAll(dataScopeService.visibleUserIds("attendance:approve_remote"));
        visibleUsers.addAll(dataScopeService.visibleUserIds("attendance:manual_checkout"));
        visibleUsers.addAll(dataScopeService.visibleUserIds("attendance:read"));
        if (visibleUsers.isEmpty()) {
            return List.of();
        }
        List<FaceVerificationJobStatus> filterStatuses = (statuses == null || statuses.isEmpty()) ? null : statuses;
        Date sqlDate = workDate != null ? Date.valueOf(workDate) : null;
        List<FaceVerificationJob> jobs = jobRepository.findForAdminReview(
                visibleUsers, filterStatuses, sqlDate, PageRequest.of(0, 100));

        Map<Long, User> userMap = new HashMap<>();
        for (User u : userRepository.findByIdIn(jobs.stream().map(FaceVerificationJob::getUserId).collect(java.util.stream.Collectors.toSet()))) {
            userMap.put(u.getId(), u);
        }
        Map<Long, Shift> shiftMap = new HashMap<>();
        for (Shift s : shiftRepository.findAllById(jobs.stream().map(FaceVerificationJob::getShiftId).collect(java.util.stream.Collectors.toSet()))) {
            shiftMap.put(s.getId(), s);
        }

        List<VerificationDtos.AdminVerificationJobDto> out = new ArrayList<>(jobs.size());
        for (FaceVerificationJob job : jobs) {
            User target = userMap.get(job.getUserId());
            Shift shift = shiftMap.get(job.getShiftId());
            List<String> frameUrls = parseKeys(job.getFrameKeysJson()).stream()
                    .map(fileStorageService::buildObjectUrl)
                    .toList();
            List<VerificationDtos.AdminVerificationMessageDto> msgDtos =
                    messageRepository.findByJobIdOrderByCreatedAtAsc(job.getId()).stream()
                            .map(m -> new VerificationDtos.AdminVerificationMessageDto(
                                    m.getMessageId(),
                                    m.getDirection().name(),
                                    m.getQueueName(),
                                    m.getDeliveryStatus().name(),
                                    m.getAttemptNo(),
                                    m.getErrorDetail(),
                                    m.getCreatedAt(),
                                    m.getProcessedAt()
                            ))
                            .toList();
            out.add(new VerificationDtos.AdminVerificationJobDto(
                    job.getJobUuid(),
                    job.getUserId(),
                    target != null ? target.getFullName() : null,
                    target != null ? target.getEmail() : null,
                    job.getShiftId(),
                    shift != null ? shift.getShiftName() : null,
                    job.getWorkDate() != null ? job.getWorkDate().toString() : null,
                    job.getEventType() != null ? job.getEventType().name() : null,
                    job.getStatus() != null ? job.getStatus().name() : null,
                    job.getVerifyResultCode(),
                    job.getErrorMessage(),
                    job.getCapturedAt(),
                    job.getLatitude(),
                    job.getLongitude(),
                    job.getRetryCount(),
                    job.getPublishAttempts(),
                    job.getAttendanceId(),
                    job.getAttendanceLogId(),
                    fileStorageService.buildObjectUrl(job.getBestFrameKey()),
                    frameUrls,
                    job.getResultPayloadJson(),
                    job.getReviewAction(),
                    job.getReviewReason(),
                    job.getReviewedAt(),
                    msgDtos
            ));
        }
        return out;
    }

    @Transactional
    public VerificationDtos.VerificationJobStatusDto retryJob(String jobUuid) {
        User operator = authenticatedUserService.getCurrentUser();
        FaceVerificationJob job = jobRepository.findByJobUuidForUpdate(jobUuid)
                .orElseThrow(() -> new AppException(ErrorCode.VERIFICATION_JOB_NOT_FOUND));

        assertOperatorCanManageUser(operator, job.getUserId());
        if (job.getStatus() != FaceVerificationJobStatus.FAILED_SYSTEM
                && job.getStatus() != FaceVerificationJobStatus.FAILED_VERIFY) {
            throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                    "Chỉ có thể chạy lại yêu cầu đang ở trạng thái lỗi hệ thống hoặc xác thực thất bại.");
        }

        User target = userRepository.findById(job.getUserId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (target.getFaceEncoding() == null || target.getFaceEncoding().isBlank()) {
            throw new AppException(ErrorCode.FACE_NOT_REGISTERED);
        }

        String oldStatus = job.getStatus().name();
        int nextRetry = job.getRetryCount() + 1;
        String messageId = UUID.randomUUID().toString();
        try {
            List<String> frameKeys = parseKeys(job.getFrameKeysJson());
            List<Double> knownEncoding = objectMapper.readValue(target.getFaceEncoding(), new TypeReference<>() {});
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
            job.setErrorMessage(null);
            job.setReviewedByUserId(operator.getId());
            job.setReviewAction("RETRY");
            job.setReviewedAt(LocalDateTime.now());
            FaceVerificationJob saved = jobRepository.save(job);

            messageRepository.save(FaceVerificationMessage.builder()
                    .messageId(messageId)
                    .jobId(saved.getId())
                    .direction(FaceVerificationMessageDirection.OUTBOX_REQUEST)
                    .queueName(requestQueueName)
                    .deliveryStatus(FaceVerificationDeliveryStatus.PENDING)
                    .attemptNo(nextRetry + 1)
                    .payloadJson(objectMapper.writeValueAsString(payload))
                    .build());

            auditLogService.record("FACE_VERIFICATION_RETRY", "FaceVerificationJob", saved.getId(),
                    operator, oldStatus, "PENDING_PUBLISH (retry=" + nextRetry + ")");

            if (outboxPublisherJob != null && TransactionSynchronizationManager.isActualTransactionActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        outboxPublisherJob.publishPendingMessages();
                    }
                });
            }
            return notifier.toStatusDto(saved, null);
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể xếp lại hàng đợi: " + e.getMessage());
        }
    }

    @Transactional
    public VerificationDtos.VerificationJobStatusDto manualApprove(String jobUuid, String reason) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nêu lý do duyệt thủ công (tối đa 500 ký tự).");
        }
        User operator = authenticatedUserService.getCurrentUser();
        FaceVerificationJob job = jobRepository.findByJobUuidForUpdate(jobUuid)
                .orElseThrow(() -> new AppException(ErrorCode.VERIFICATION_JOB_NOT_FOUND));

        assertOperatorCanManageUser(operator, job.getUserId());
        if (Objects.equals(operator.getId(), job.getUserId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không được phép tự duyệt yêu cầu chấm công của chính mình.");
        }
        if (job.getStatus() == FaceVerificationJobStatus.APPLIED
                || job.getStatus() == FaceVerificationJobStatus.MANUALLY_OVERRIDDEN) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }
        if (job.getStatus() != FaceVerificationJobStatus.FAILED_SYSTEM
                && job.getStatus() != FaceVerificationJobStatus.FAILED_VERIFY
                && job.getStatus() != FaceVerificationJobStatus.SPOOF_REJECTED) {
            throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE, "Trạng thái hiện tại không thể duyệt thủ công.");
        }

        User target = userRepository.findById(job.getUserId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (target.getDepartmentId() != null) {
            LocalDate workLocalDate = job.getWorkDate() != null ? job.getWorkDate().toLocalDate() : job.getCapturedAt().toLocalDate();
            timesheetRequestGateService.assertOpenForRequest(workLocalDate, workLocalDate, target.getDepartmentId());
        }

        String oldStatus = job.getStatus().name();
        String chosenKey = job.getBestFrameKey();
        if (chosenKey == null) {
            List<String> keys = parseKeys(job.getFrameKeysJson());
            chosenKey = keys.isEmpty() ? null : keys.get(0);
        }
        String snapshotUrl = fileStorageService.buildObjectUrl(chosenKey);
        String trimmedReason = reason.trim();

        AttendanceService.AttendanceApplyResult applied;
        if (job.getEventType() == AttendanceLogEventType.CHECK_OUT) {
            applied = attendanceService.saveCheckOutAt(
                    target, job.getShiftId(), job.getCapturedAt(),
                    job.getLatitude(), job.getLongitude(), snapshotUrl,
                    AttendanceVerifyMethod.MANUAL, "Duyệt thủ công: " + trimmedReason);
        } else {
            applied = attendanceService.saveCheckInAt(
                    target, job.getShiftId(), job.getCapturedAt(),
                    job.getLatitude(), job.getLongitude(), snapshotUrl,
                    AttendanceVerifyMethod.MANUAL, "Duyệt thủ công: " + trimmedReason);
        }

        job.setBestFrameKey(chosenKey);
        job.setAttendanceId(applied.attendance().getId());
        if (applied.attendanceLog() != null) {
            job.setAttendanceLogId(applied.attendanceLog().getId());
        }
        job.setStatus(FaceVerificationJobStatus.MANUALLY_OVERRIDDEN);
        job.setReviewedByUserId(operator.getId());
        job.setReviewAction("MANUAL_APPROVE");
        job.setReviewReason(trimmedReason);
        job.setReviewedAt(LocalDateTime.now());
        job.setAppliedAt(LocalDateTime.now());
        FaceVerificationJob saved = jobRepository.save(job);

        auditLogService.record("FACE_VERIFICATION_MANUAL_APPROVE", "FaceVerificationJob", saved.getId(),
                operator, oldStatus, "MANUALLY_OVERRIDDEN: " + trimmedReason);
        notifier.notifyUser(saved, applied.attendance().getWorkedMinutes());
        return notifier.toStatusDto(saved, applied.attendance().getWorkedMinutes());
    }

    @Transactional
    public VerificationDtos.VerificationJobStatusDto manualReject(String jobUuid, String reason) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nêu lý do từ chối (tối đa 500 ký tự).");
        }
        User operator = authenticatedUserService.getCurrentUser();
        FaceVerificationJob job = jobRepository.findByJobUuidForUpdate(jobUuid)
                .orElseThrow(() -> new AppException(ErrorCode.VERIFICATION_JOB_NOT_FOUND));

        assertOperatorCanManageUser(operator, job.getUserId());
        if (Objects.equals(operator.getId(), job.getUserId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không được phép tự xử lý yêu cầu chấm công của chính mình.");
        }
        if (job.getStatus() == FaceVerificationJobStatus.APPLIED
                || job.getStatus() == FaceVerificationJobStatus.MANUALLY_OVERRIDDEN) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED);
        }

        String oldStatus = job.getStatus().name();
        String trimmedReason = reason.trim();
        job.setStatus(FaceVerificationJobStatus.MANUALLY_OVERRIDDEN);
        job.setReviewedByUserId(operator.getId());
        job.setReviewAction("MANUAL_REJECT");
        job.setReviewReason(trimmedReason);
        job.setReviewedAt(LocalDateTime.now());
        FaceVerificationJob saved = jobRepository.save(job);

        auditLogService.record("FACE_VERIFICATION_MANUAL_REJECT", "FaceVerificationJob", saved.getId(),
                operator, oldStatus, "MANUAL_REJECT: " + trimmedReason);
        return notifier.toStatusDto(saved, null);
    }

    private void assertOperatorCanManageUser(User operator, Long targetUserId) {
        if (operator == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        boolean allowed = dataScopeService.canAccessUser(targetUserId, "attendance:approve_remote")
                || dataScopeService.canAccessUser(targetUserId, "attendance:manual_checkout");
        if (!allowed) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xử lý hàng đợi chấm công của nhân viên này.");
        }
    }

    private List<String> parseKeys(String frameKeysJson) {
        if (frameKeysJson == null || frameKeysJson.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(frameKeysJson, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }
}
