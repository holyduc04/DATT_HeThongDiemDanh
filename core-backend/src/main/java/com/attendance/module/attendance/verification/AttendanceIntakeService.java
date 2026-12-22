package com.attendance.module.attendance.verification;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.LocationService;
import com.attendance.module.attendance.statemachine.AttendanceContext;
import com.attendance.module.attendance.statemachine.AttendanceStateFactory;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.system.service.FileStorageService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Date;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Mắt xích #2: Tiếp nhận yêu cầu Check-in/Check-out bất đồng bộ, khóa thứ tự ca,
 * tải 3 frame lên MinIO (Claim-Check), ghi TX1 (Job PENDING_PUBLISH + Outbox PENDING) và trả ngay 202.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceIntakeService {

    private static final List<FaceVerificationJobStatus> IN_FLIGHT_STATUSES = List.of(
            FaceVerificationJobStatus.PENDING_PUBLISH,
            FaceVerificationJobStatus.QUEUED,
            FaceVerificationJobStatus.PROCESSING,
            FaceVerificationJobStatus.VERIFIED_MATCH
    );

    private final FaceVerificationJobRepository jobRepository;
    private final FaceVerificationMessageRepository messageRepository;
    private final AttendanceRepository attendanceRepository;
    private final AttendanceService attendanceService;
    private final LocationService locationService;
    private final AttendanceStateFactory attendanceStateFactory;
    private final FileStorageService fileStorageService;
    private final ObjectMapper objectMapper;

    private static final ExecutorService OUTBOX_TRIGGER_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private OutboxPublisherJob outboxPublisherJob;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TransactionTemplate transactionTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.EffectiveDayRuleService effectiveDayRuleService;

    private boolean isRemoteWithoutGpsAllowed(User user, Long requestedShiftId) {
        if (effectiveDayRuleService == null || user == null) {
            return false;
        }
        java.time.LocalDate today = java.time.LocalDate.now();
        Shift shift = null;
        try {
            shift = attendanceService.getScheduledShift(user, Date.valueOf(today), requestedShiftId);
        } catch (Exception ignored) {
            // Fallback về quy tắc cấp ngày/chi nhánh khi chưa phân giải được ca cụ thể
        }
        return effectiveDayRuleService.resolve(user, today, shift).allowRemoteWithoutGps();
    }

    @Value("${attendance.ai.queue.request:verify.request.q}")
    private String requestQueueName = "verify.request.q";

    public VerificationDtos.VerificationJobStatusDto intake(
            User user,
            AttendanceLogEventType eventType,
            Long requestedShiftId,
            List<String> frames,
            Double latitude,
            Double longitude,
            String idempotencyKeyHeader) {
        return intake(user, eventType, requestedShiftId, frames, latitude, longitude, null, idempotencyKeyHeader, null);
    }

    public VerificationDtos.VerificationJobStatusDto intake(
            User user,
            AttendanceLogEventType eventType,
            Long requestedShiftId,
            List<String> frames,
            Double latitude,
            Double longitude,
            Double accuracy,
            String idempotencyKeyHeader,
            String clientIp) {

        long intakeStartedNanos = System.nanoTime();

        if (user == null || user.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        Map<String, String> gpsMap = new HashMap<>();
        if (latitude != null) gpsMap.put("lat", String.valueOf(latitude));
        if (longitude != null) gpsMap.put("lng", String.valueOf(longitude));
        if (accuracy != null) gpsMap.put("accuracy", String.valueOf(accuracy));
        String actionName = eventType == AttendanceLogEventType.CHECK_OUT ? "Check-out" : "Check-in";
        if (!isRemoteWithoutGpsAllowed(user, requestedShiftId)) {
            String gpsError = (user.getBranch() != null
                    && user.getBranch().getLatitude() != null
                    && user.getBranch().getLongitude() != null)
                    ? locationService.validateBranchLocation(user.getBranch(), gpsMap, clientIp, actionName)
                    : locationService.validateGps(gpsMap, actionName);
            if (gpsError != null) {
                throw new AppException(ErrorCode.OUT_OF_GEOFENCE, gpsError);
            }
        }

        if (frames == null || frames.isEmpty()) {
            throw new AppException(ErrorCode.FACE_IMAGE_MISSING);
        }
        List<byte[]> decodedFrames = decodeFramesOnce(frames);
        if (decodedFrames.size() >= 3 && hasDuplicateFrameBytes(decodedFrames)) {
            throw new AppException(ErrorCode.FACE_SPOOF_DETECTED,
                    "Ảnh chấm công trùng lặp liên tiếp; vui lòng giữ camera trực tiếp trước mặt.");
        }
        if (user.getFaceEncoding() == null || user.getFaceEncoding().isBlank()) {
            throw new AppException(ErrorCode.FACE_NOT_REGISTERED);
        }

        if (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank()) {
            Optional<FaceVerificationJob> existingByKey = jobRepository.findByIdempotencyKey(idempotencyKeyHeader.trim());
            if (existingByKey.isPresent()) {
                FaceVerificationJob found = existingByKey.get();
                if (!found.getUserId().equals(user.getId())) {
                    throw new AppException(ErrorCode.AUTH_FORBIDDEN);
                }
                return toAcceptedDto(found);
            }
        }

        LocalDateTime capturedAt = LocalDateTime.now();
        Date today = Date.valueOf(capturedAt.toLocalDate());
        AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
        Long targetShiftId;
        Date workDate = today;

        if (eventType == AttendanceLogEventType.CHECK_IN) {
            if (!attendanceContext.getCurrentState().canCheckIn()) {
                throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-in! Trạng thái hiện tại: %s",
                                attendanceContext.getCurrentState().getLifecycleState().getDescription()));
            }
            Shift shift = attendanceService.getScheduledShift(user, today, requestedShiftId);
            attendanceService.assertWithinCheckInWindow(shift, user, capturedAt, today);
            targetShiftId = shift.getId();
            Optional<Attendance> optAtt = attendanceRepository.findByUserIdAndDateAndShiftId(user.getId(), today, targetShiftId);
            if (optAtt.isPresent() && optAtt.get().getStatus() != AttendanceStatus.REJECTED) {
                throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                        "Ca này đã có bản ghi chấm công hoặc đơn từ xa đang chờ duyệt.");
            }
        } else {
            // Chính sách chặt: CHECK_IN đang chờ trong queue thì chặn CHECK_OUT (409); cần CHECK_IN đã APPLIED.
            Optional<Attendance> activeAtt = Optional.ofNullable(attendanceContext.getAttendance())
                    .filter(a -> a.getCheckInTime() != null && a.getCheckOutTime() == null);
            if (activeAtt.isEmpty() && requestedShiftId != null) {
                boolean checkInInFlight = jobRepository.existsActiveJob(
                        user.getId(), today, requestedShiftId, AttendanceLogEventType.CHECK_IN, IN_FLIGHT_STATUSES);
                if (checkInInFlight) {
                    throw new AppException(ErrorCode.VERIFICATION_JOB_IN_PROGRESS,
                            "Lượt Check-in của ca này đang được xác thực, vui lòng đợi hoàn tất trước khi Check-out.");
                }
            }
            if (!attendanceContext.getCurrentState().canCheckOut()) {
                if (jobRepository.existsActiveJob(
                        user.getId(), today, requestedShiftId != null ? requestedShiftId : 0L,
                        AttendanceLogEventType.CHECK_IN, IN_FLIGHT_STATUSES)) {
                    throw new AppException(ErrorCode.VERIFICATION_JOB_IN_PROGRESS,
                            "Lượt Check-in đang được xác thực, vui lòng đợi hoàn tất trước khi Check-out.");
                }
                throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-out! Trạng thái hiện tại: %s",
                                attendanceContext.getCurrentState().getLifecycleState().getDescription()));
            }
            Attendance att = attendanceContext.getAttendance();
            targetShiftId = att != null && att.getShift() != null ? att.getShift().getId() : requestedShiftId;
            if (att != null && att.getDate() != null) {
                workDate = att.getDate();
            }
            if (targetShiftId == null) {
                throw new AppException(ErrorCode.ATTENDANCE_NOT_CHECKED_IN);
            }
            if (jobRepository.existsActiveJob(
                    user.getId(), workDate, targetShiftId, AttendanceLogEventType.CHECK_IN, IN_FLIGHT_STATUSES)) {
                throw new AppException(ErrorCode.VERIFICATION_JOB_IN_PROGRESS,
                        "Lượt Check-in của ca này đang được xác thực, vui lòng đợi hoàn tất trước khi Check-out.");
            }
        }

        String jobUuid = UUID.randomUUID().toString();
        long frameUploadStartedNanos = System.nanoTime();
        List<String> storedKeys = uploadFramesInParallel(jobUuid, decodedFrames);
        long frameUploadMs = (System.nanoTime() - frameUploadStartedNanos) / 1_000_000;

        List<Double> knownEncoding;
        String frameKeysJson;
        String outboxPayloadJson;
        String messageId = UUID.randomUUID().toString();
        try {
            knownEncoding = objectMapper.readValue(user.getFaceEncoding(), new TypeReference<>() {});
            frameKeysJson = objectMapper.writeValueAsString(storedKeys);
            Map<String, Object> outboxPayload = new LinkedHashMap<>();
            outboxPayload.put("messageId", messageId);
            outboxPayload.put("jobUuid", jobUuid);
            outboxPayload.put("userId", user.getId());
            outboxPayload.put("eventType", eventType.name());
            outboxPayload.put("frameKeys", storedKeys);
            outboxPayload.put("knownEncoding", knownEncoding);
            outboxPayload.put("capturedAt", capturedAt.toString());
            outboxPayloadJson = objectMapper.writeValueAsString(outboxPayload);
        } catch (Exception e) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể chuẩn bị dữ liệu xác thực: " + e.getMessage());
        }

        String idempKey = (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank())
                ? idempotencyKeyHeader.trim()
                : jobUuid;

        final Long finalTargetShiftId = targetShiftId;
        final Date finalWorkDate = workDate;
        FaceVerificationJob savedJob;
        try {
            savedJob = executeInShortTransaction(() -> persistJobAndOutbox(
                    jobUuid, idempKey, user.getId(), finalTargetShiftId, finalWorkDate,
                    eventType, capturedAt, latitude, longitude, frameKeysJson, messageId, outboxPayloadJson));
        } catch (RuntimeException ex) {
            for (String uploaded : storedKeys) {
                try {
                    fileStorageService.deleteObjectByKey(uploaded);
                } catch (Exception cleanupEx) {
                    log.warn("Không thể dọn ảnh tạm {} sau khi TX1 thất bại: {}", uploaded, cleanupEx.getMessage());
                }
            }
            throw ex;
        }

        if (outboxPublisherJob != null) {
            CompletableFuture.runAsync(() -> {
                try {
                    outboxPublisherJob.publishPendingMessages();
                } catch (Exception ex) {
                    log.debug("Kích hoạt phát hành Outbox tức thì gặp lỗi tạm thời (sẽ quét bù): {}", ex.getMessage());
                }
            }, OUTBOX_TRIGGER_EXECUTOR);
        }

        log.info("[PIPELINE_TIMING] job={} stage=intake event={} frame_count={} frame_upload_ms={} intake_total_ms={}",
                jobUuid, eventType, frames.size(), frameUploadMs,
                (System.nanoTime() - intakeStartedNanos) / 1_000_000);

        return toAcceptedDto(savedJob);
    }

    public VerificationDtos.VerificationJobStatusDto intakeWithPresignedKeys(
            User user,
            AttendanceLogEventType eventType,
            Long requestedShiftId,
            String requestedJobUuid,
            List<String> frameKeys,
            Double latitude,
            Double longitude,
            Double accuracy,
            String idempotencyKeyHeader,
            String clientIp) {

        long intakeStartedNanos = System.nanoTime();

        if (user == null || user.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        Map<String, String> gpsMap = new HashMap<>();
        if (latitude != null) gpsMap.put("lat", String.valueOf(latitude));
        if (longitude != null) gpsMap.put("lng", String.valueOf(longitude));
        if (accuracy != null) gpsMap.put("accuracy", String.valueOf(accuracy));
        String actionName = eventType == AttendanceLogEventType.CHECK_OUT ? "Check-out" : "Check-in";
        if (!isRemoteWithoutGpsAllowed(user, requestedShiftId)) {
            String gpsError = (user.getBranch() != null
                    && user.getBranch().getLatitude() != null
                    && user.getBranch().getLongitude() != null)
                    ? locationService.validateBranchLocation(user.getBranch(), gpsMap, clientIp, actionName)
                    : locationService.validateGps(gpsMap, actionName);
            if (gpsError != null) {
                throw new AppException(ErrorCode.OUT_OF_GEOFENCE, gpsError);
            }
        }

        if (frameKeys == null || frameKeys.isEmpty() || frameKeys.size() > 3) {
            throw new AppException(ErrorCode.FACE_IMAGE_MISSING);
        }
        String requiredPrefix = "verification-jobs/user-" + user.getId() + "/";
        Set<String> seenKeys = new HashSet<>();
        for (String key : frameKeys) {
            if (key == null || key.isBlank() || key.contains("..") || !key.startsWith(requiredPrefix) || !seenKeys.add(key)) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Đường dẫn ảnh xác thực không hợp lệ hoặc không thuộc tài khoản hiện tại.");
            }
        }
        if (user.getFaceEncoding() == null || user.getFaceEncoding().isBlank()) {
            throw new AppException(ErrorCode.FACE_NOT_REGISTERED);
        }

        if (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank()) {
            Optional<FaceVerificationJob> existingByKey = jobRepository.findByIdempotencyKey(idempotencyKeyHeader.trim());
            if (existingByKey.isPresent()) {
                FaceVerificationJob found = existingByKey.get();
                if (!found.getUserId().equals(user.getId())) {
                    throw new AppException(ErrorCode.AUTH_FORBIDDEN);
                }
                return toAcceptedDto(found);
            }
        }

        LocalDateTime capturedAt = LocalDateTime.now();
        Date today = Date.valueOf(capturedAt.toLocalDate());
        AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
        Long targetShiftId;
        Date workDate = today;

        if (eventType == AttendanceLogEventType.CHECK_IN) {
            if (!attendanceContext.getCurrentState().canCheckIn()) {
                throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-in! Trạng thái hiện tại: %s",
                                attendanceContext.getCurrentState().getLifecycleState().getDescription()));
            }
            Shift shift = attendanceService.getScheduledShift(user, today, requestedShiftId);
            attendanceService.assertWithinCheckInWindow(shift, user, capturedAt, today);
            targetShiftId = shift.getId();
            Optional<Attendance> optAtt = attendanceRepository.findByUserIdAndDateAndShiftId(user.getId(), today, targetShiftId);
            if (optAtt.isPresent() && optAtt.get().getStatus() != AttendanceStatus.REJECTED) {
                throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                        "Ca này đã có bản ghi chấm công hoặc đơn từ xa đang chờ duyệt.");
            }
        } else {
            Optional<Attendance> activeAtt = Optional.ofNullable(attendanceContext.getAttendance())
                    .filter(a -> a.getCheckInTime() != null && a.getCheckOutTime() == null);
            if (activeAtt.isEmpty() && requestedShiftId != null) {
                boolean checkInInFlight = jobRepository.existsActiveJob(
                        user.getId(), today, requestedShiftId, AttendanceLogEventType.CHECK_IN, IN_FLIGHT_STATUSES);
                if (checkInInFlight) {
                    throw new AppException(ErrorCode.VERIFICATION_JOB_IN_PROGRESS,
                            "Lượt Check-in của ca này đang được xác thực, vui lòng đợi hoàn tất trước khi Check-out.");
                }
            }
            if (!attendanceContext.getCurrentState().canCheckOut()) {
                throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-out! Trạng thái hiện tại: %s",
                                attendanceContext.getCurrentState().getLifecycleState().getDescription()));
            }
            Attendance att = attendanceContext.getAttendance();
            targetShiftId = att != null && att.getShift() != null ? att.getShift().getId() : requestedShiftId;
            if (att != null && att.getDate() != null) {
                workDate = att.getDate();
            }
            if (targetShiftId == null) {
                throw new AppException(ErrorCode.ATTENDANCE_NOT_CHECKED_IN);
            }
        }

        String jobUuid = (requestedJobUuid != null && !requestedJobUuid.isBlank())
                ? requestedJobUuid.trim()
                : UUID.randomUUID().toString();

        List<Double> knownEncoding;
        String frameKeysJson;
        String outboxPayloadJson;
        String messageId = UUID.randomUUID().toString();
        try {
            knownEncoding = objectMapper.readValue(user.getFaceEncoding(), new TypeReference<>() {});
            frameKeysJson = objectMapper.writeValueAsString(frameKeys);
            Map<String, Object> outboxPayload = new LinkedHashMap<>();
            outboxPayload.put("messageId", messageId);
            outboxPayload.put("jobUuid", jobUuid);
            outboxPayload.put("userId", user.getId());
            outboxPayload.put("eventType", eventType.name());
            outboxPayload.put("frameKeys", frameKeys);
            outboxPayload.put("knownEncoding", knownEncoding);
            outboxPayload.put("capturedAt", capturedAt.toString());
            outboxPayloadJson = objectMapper.writeValueAsString(outboxPayload);
        } catch (Exception e) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể chuẩn bị dữ liệu xác thực: " + e.getMessage());
        }

        String idempKey = (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank())
                ? idempotencyKeyHeader.trim()
                : jobUuid;

        final Long finalTargetShiftId = targetShiftId;
        final Date finalWorkDate = workDate;
        FaceVerificationJob savedJob = executeInShortTransaction(() -> persistJobAndOutbox(
                jobUuid, idempKey, user.getId(), finalTargetShiftId, finalWorkDate,
                eventType, capturedAt, latitude, longitude, frameKeysJson, messageId, outboxPayloadJson));

        if (outboxPublisherJob != null) {
            CompletableFuture.runAsync(() -> {
                try {
                    outboxPublisherJob.publishPendingMessages();
                } catch (Exception ex) {
                    log.debug("Kích hoạt phát hành Outbox tức thì gặp lỗi tạm thời (sẽ quét bù): {}", ex.getMessage());
                }
            }, OUTBOX_TRIGGER_EXECUTOR);
        }

        log.info("[PIPELINE_TIMING] job={} stage=intake_presigned event={} frame_count={} intake_total_ms={}",
                jobUuid, eventType, frameKeys.size(), (System.nanoTime() - intakeStartedNanos) / 1_000_000);

        return toAcceptedDto(savedJob);
    }

    private FaceVerificationJob executeInShortTransaction(java.util.function.Supplier<FaceVerificationJob> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    private FaceVerificationJob persistJobAndOutbox(
            String jobUuid,
            String idempKey,
            Long userId,
            Long targetShiftId,
            Date workDate,
            AttendanceLogEventType eventType,
            LocalDateTime capturedAt,
            Double latitude,
            Double longitude,
            String frameKeysJson,
            String messageId,
            String outboxPayloadJson) {
        if (jobRepository.existsActiveJob(userId, workDate, targetShiftId, eventType, IN_FLIGHT_STATUSES)) {
            throw new AppException(ErrorCode.VERIFICATION_JOB_IN_PROGRESS);
        }
        FaceVerificationJob job = FaceVerificationJob.builder()
                .jobUuid(jobUuid)
                .idempotencyKey(idempKey)
                .userId(userId)
                .shiftId(targetShiftId)
                .workDate(workDate)
                .eventType(eventType)
                .capturedAt(capturedAt)
                .latitude(latitude)
                .longitude(longitude)
                .frameKeysJson(frameKeysJson)
                .status(FaceVerificationJobStatus.PENDING_PUBLISH)
                .build();
        FaceVerificationJob savedJob = jobRepository.save(job);

        FaceVerificationMessage outboxMsg = FaceVerificationMessage.builder()
                .messageId(messageId)
                .jobId(savedJob.getId())
                .direction(FaceVerificationMessageDirection.OUTBOX_REQUEST)
                .queueName(requestQueueName)
                .deliveryStatus(FaceVerificationDeliveryStatus.PENDING)
                .attemptNo(1)
                .payloadJson(outboxPayloadJson)
                .build();
        messageRepository.save(outboxMsg);
        return savedJob;
    }

    private VerificationDtos.VerificationJobStatusDto toAcceptedDto(FaceVerificationJob job) {
        return new VerificationDtos.VerificationJobStatusDto(
                job.getJobUuid(),
                job.getStatus().name(),
                job.getEventType().name(),
                job.getVerifyResultCode(),
                "Đã tiếp nhận yêu cầu chấm công, đang xác thực khuôn mặt...",
                job.getCapturedAt(),
                job.getAttendanceId(),
                job.getAttendanceLogId(),
                null,
                null,
                null
        );
    }

    private List<String> uploadFramesInParallel(String jobUuid, List<byte[]> decodedFrames) {
        if (decodedFrames.size() == 1) {
            String key = fileStorageService.saveVerificationFrameBytes(jobUuid, 0, decodedFrames.get(0));
            if (key == null) {
                throw new AppException(ErrorCode.FILE_STORAGE_ERROR, "Không thể lưu ảnh tạm xác thực lên MinIO.");
            }
            return List.of(key);
        }
        List<String> keys = new ArrayList<>(decodedFrames.size());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<String>> futures = new ArrayList<>(decodedFrames.size());
            for (int i = 0; i < decodedFrames.size(); i++) {
                final int idx = i;
                final byte[] frameBytes = decodedFrames.get(i);
                futures.add(CompletableFuture.supplyAsync(
                        () -> fileStorageService.saveVerificationFrameBytes(jobUuid, idx, frameBytes), executor));
            }
            boolean failed = false;
            for (CompletableFuture<String> future : futures) {
                try {
                    String key = future.join();
                    if (key == null) {
                        failed = true;
                    } else {
                        keys.add(key);
                    }
                } catch (Exception ex) {
                    failed = true;
                }
            }
            if (failed || keys.size() != decodedFrames.size()) {
                for (String uploaded : keys) {
                    fileStorageService.deleteObjectByKey(uploaded);
                }
                throw new AppException(ErrorCode.FILE_STORAGE_ERROR, "Không thể lưu ảnh tạm xác thực lên MinIO.");
            }
            return keys;
        }
    }

    private List<byte[]> decodeFramesOnce(List<String> frames) {
        List<byte[]> decoded = new ArrayList<>(frames.size());
        Base64.Decoder decoder = Base64.getDecoder();
        for (String frame : frames) {
            if (frame == null || frame.isEmpty()) {
                throw new AppException(ErrorCode.FACE_IMAGE_MISSING);
            }
            int commaIdx = frame.indexOf(',');
            String payload = commaIdx >= 0 ? frame.substring(commaIdx + 1) : frame;
            try {
                decoded.add(decoder.decode(payload));
            } catch (IllegalArgumentException ex) {
                throw new AppException(ErrorCode.FACE_IMAGE_MISSING, "Ảnh chấm công không hợp lệ.");
            }
        }
        return decoded;
    }

    private boolean hasDuplicateFrameBytes(List<byte[]> decodedFrames) {
        for (int i = 0; i < decodedFrames.size(); i++) {
            for (int j = i + 1; j < decodedFrames.size(); j++) {
                if (Arrays.equals(decodedFrames.get(i), decodedFrames.get(j))) {
                    return true;
                }
            }
        }
        return false;
    }
}
