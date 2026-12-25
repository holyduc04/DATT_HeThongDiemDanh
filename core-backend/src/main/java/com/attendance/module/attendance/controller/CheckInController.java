package com.attendance.module.attendance.controller;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.AttendanceVerifyMethod;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.attendance.service.LocationService;
import com.attendance.module.attendance.statemachine.AttendanceContext;
import com.attendance.module.attendance.statemachine.AttendanceState;
import com.attendance.module.attendance.statemachine.AttendanceStateFactory;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.enums.FaceVerifyResult;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.auth.model.User;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.FaceAiClient;
import com.attendance.module.auth.service.DataScopeService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class CheckInController {

    private final FaceAiClient faceAiClient;
    private final AttendanceService attendanceService;
    private final ObjectMapper objectMapper;
    private final AttendanceRepository attendanceRepository;
    private final com.attendance.module.auth.service.AuthenticatedUserService authenticatedUserService;
    private final com.attendance.module.system.repository.AuditLogRepository auditLogRepository;
    private final com.attendance.module.attendance.service.LocationService locationService;
    private final com.attendance.module.system.service.FileStorageService fileStorageService;
    private final DataScopeService dataScopeService;
    private final com.attendance.module.attendance.statemachine.AttendanceStateFactory attendanceStateFactory;

    @org.springframework.beans.factory.annotation.Value("${attendance.ai.verify-async-enabled:false}")
    private boolean verifyAsyncEnabled = false;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.attendance.verification.AttendanceIntakeService attendanceIntakeService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.attendance.verification.FaceVerificationJobRepository verificationJobRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.attendance.verification.VerificationNotifier verificationNotifier;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.EffectiveDayRuleService effectiveDayRuleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.attendance.service.TimesheetRequestGateService requestGate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.auth.repository.UserRepository userRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.schedule.repository.ShiftRepository shiftRepository;

    @PostMapping("/presign-frames")
    public ResponseEntity<ApiResponse<Map<String, Object>>> presignVerificationFrames(
            @RequestBody(required = false) Map<String, Object> payload) {
        User currentUser = authenticatedUserService.getCurrentUser();
        int count = 3;
        if (payload != null && payload.get("frameCount") != null) {
            try {
                count = Math.max(1, Math.min(3, Integer.parseInt(payload.get("frameCount").toString())));
            } catch (NumberFormatException ignored) {
                count = 3;
            }
        }
        String jobUuid = java.util.UUID.randomUUID().toString();
        List<Map<String, String>> uploads = fileStorageService.generatePresignedUploadUrls(
                currentUser.getId(), jobUuid, count, 120);
        Map<String, Object> data = new HashMap<>();
        data.put("jobUuid", jobUuid);
        data.put("uploads", uploads);
        return ResponseEntity.ok(ApiResponse.success("Đã tạo đường dẫn tải ảnh trực tiếp.", data));
    }

    @PostMapping("/face-check-in")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkInWithFace(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody Map<String, Object> payload,
            jakarta.servlet.http.HttpServletRequest request) {
        String clientIp = extractClientIp(request);
        if (verifyAsyncEnabled && attendanceIntakeService != null) {
            User currentUser = authenticatedUserService.getCurrentUser();
            Map<String, String> gps = extractGps(payload);
            Long shiftId = payload.get("shiftId") == null ? null : Long.valueOf(payload.get("shiftId").toString());
            List<String> frameKeys = extractStringList(payload, "frameKeys");
            com.attendance.module.attendance.verification.VerificationDtos.VerificationJobStatusDto accepted;
            if (!frameKeys.isEmpty()) {
                String jobUuid = payload.get("jobUuid") == null ? null : payload.get("jobUuid").toString();
                accepted = attendanceIntakeService.intakeWithPresignedKeys(
                        currentUser, AttendanceLogEventType.CHECK_IN, shiftId, jobUuid, frameKeys,
                        parseCoordinate(gps.get("lat")), parseCoordinate(gps.get("lng")),
                        parseCoordinate(gps.get("accuracy")), idempotencyKey, clientIp);
            } else {
                accepted = attendanceIntakeService.intake(
                        currentUser, AttendanceLogEventType.CHECK_IN, shiftId, extractFrames(payload),
                        parseCoordinate(gps.get("lat")), parseCoordinate(gps.get("lng")),
                        parseCoordinate(gps.get("accuracy")), idempotencyKey, clientIp);
            }
            Map<String, Object> data = new HashMap<>();
            data.put("jobUuid", accepted.jobUuid());
            data.put("status", accepted.status());
            data.put("capturedAt", accepted.capturedAt());
            data.put("message", accepted.message());
            return ResponseEntity.status(org.springframework.http.HttpStatus.ACCEPTED)
                    .body(ApiResponse.success(accepted.message(), data));
        }
        User user = authenticatedUserService.getCurrentUser();
        Map<String, String> gps = extractGps(payload);
        Long syncShiftId = payload.get("shiftId") == null ? null : Long.valueOf(payload.get("shiftId").toString());
        String gpsError = validateLocationForUser(user, syncShiftId, gps, clientIp, "Check-in");
        if (gpsError != null) {
            throw new AppException(ErrorCode.OUT_OF_GEOFENCE, gpsError);
        }

        List<String> frames = extractFrames(payload);
        if (frames.isEmpty()) {
            throw new AppException(ErrorCode.FACE_IMAGE_MISSING);
        }
        if (user.getFaceEncoding() == null) {
            throw new AppException(ErrorCode.FACE_NOT_REGISTERED);
        }

        try {
            // Guard kiểm tra State Machine hợp lệ trước khi gọi AI và cập nhật DB
            com.attendance.module.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory
                    .createContextForUser(user);
            if (!attendanceContext.getCurrentState().canCheckIn()) {
                throw new AppException(
                        ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-in! Trạng thái hiện tại: %s",
                                attendanceContext.getCurrentState().getLifecycleState().getDescription()));
            }

            java.sql.Date today = new java.sql.Date(System.currentTimeMillis());
            Long shiftId = payload.get("shiftId") == null ? null : Long.valueOf(payload.get("shiftId").toString());
            com.attendance.module.schedule.model.Shift shift = attendanceService.getScheduledShift(user, today,
                    shiftId);
            attendanceService.assertWithinCheckInWindow(shift, user, LocalDateTime.now(), today);
            Optional<Attendance> optAtt = attendanceRepository.findByUserIdAndDateAndShiftId(user.getId(), today,
                    shift.getId());
            if (optAtt.isPresent() && optAtt.get().getStatus() != com.attendance.enums.AttendanceStatus.REJECTED) {
                throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE,
                        "Ca này đã có bản ghi chấm công hoặc đơn từ xa đang chờ duyệt.");
            }

            List<Double> knownEncoding = objectMapper.readValue(
                    user.getFaceEncoding(), new TypeReference<List<Double>>() {
                    });

            // Buffer 3-frame: liveness truoc, verify 1:1 sau cho tung frame,
            // majority vote >=2/3 MATCH (khong luu snapshot khi fail).
            FramesResult framesResult = verifyFrames(frames, knownEncoding);
            if (framesResult.result != FaceVerifyResult.MATCH) {
                throwFaceErrorException(framesResult.result);
            }

            Attendance savedAtt;
            if (optAtt.isPresent() && optAtt.get().getStatus() == com.attendance.enums.AttendanceStatus.REJECTED) {
                savedAtt = attendanceService.reCheckIn(optAtt.get(), user, null);
            } else {
                savedAtt = attendanceContext.getCurrentState().handleCheckIn(attendanceContext, shift.getId());
            }

            if (savedAtt != null) {
                attendanceService.enrichLatestLogMetadata(savedAtt.getId(), AttendanceLogEventType.CHECK_IN,
                        parseCoordinate(gps.get("lat")), parseCoordinate(gps.get("lng")), null);
            }

            // Async snapshot upload - non-blocking for client response (<100ms)
            if (framesResult.bestFrame != null && savedAtt != null) {
                attendanceService.uploadAndAttachSnapshotAsync(savedAtt.getId(), false, framesResult.bestFrame,
                        user.getId());
            }

            Map<String, Object> responseData = new HashMap<>();
            responseData.put("message", "Check-in thành công!");
            responseData.put("userId", user.getId());
            responseData.put("date", today.toString());
            responseData.put("lifecycleState", attendanceContext.getCurrentState().getLifecycleState().getCode());

            return ResponseEntity.ok(ApiResponse.success("Check-in thành công!", responseData));
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Lỗi Server khi check-in: " + e.getMessage());
        }
    }

    @PostMapping("/face-check-out")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkOutWithFace(
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody Map<String, Object> payload,
            jakarta.servlet.http.HttpServletRequest request) {
        String clientIp = extractClientIp(request);
        if (verifyAsyncEnabled && attendanceIntakeService != null) {
            User currentUser = authenticatedUserService.getCurrentUser();
            Map<String, String> gps = extractGps(payload);
            Long shiftId = payload.get("shiftId") == null ? null : Long.valueOf(payload.get("shiftId").toString());
            var accepted = attendanceIntakeService.intake(
                    currentUser, AttendanceLogEventType.CHECK_OUT, shiftId, extractFrames(payload),
                    parseCoordinate(gps.get("lat")), parseCoordinate(gps.get("lng")),
                    parseCoordinate(gps.get("accuracy")), idempotencyKey, clientIp);
            Map<String, Object> data = new HashMap<>();
            data.put("jobUuid", accepted.jobUuid());
            data.put("status", accepted.status());
            data.put("capturedAt", accepted.capturedAt());
            data.put("message", accepted.message());
            return ResponseEntity.status(org.springframework.http.HttpStatus.ACCEPTED)
                    .body(ApiResponse.success(accepted.message(), data));
        }
        User user = authenticatedUserService.getCurrentUser();
        Map<String, String> gpsOut = extractGps(payload);
        Long syncOutShiftId = payload.get("shiftId") == null ? null : Long.valueOf(payload.get("shiftId").toString());
        String gpsError = validateLocationForUser(user, syncOutShiftId, gpsOut, clientIp, "Check-out");
        if (gpsError != null) {
            throw new AppException(ErrorCode.OUT_OF_GEOFENCE, gpsError);
        }

        List<String> frames = extractFrames(payload);
        if (frames.isEmpty()) {
            throw new AppException(ErrorCode.FACE_IMAGE_MISSING);
        }
        if (user.getFaceEncoding() == null) {
            throw new AppException(ErrorCode.FACE_NOT_REGISTERED);
        }

        try {
            // Guard kiểm tra State Machine hợp lệ trước khi gọi AI và cập nhật DB
            com.attendance.module.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory
                    .createContextForUser(user);
            if (!attendanceContext.getCurrentState().canCheckOut()) {
                throw new AppException(
                        ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-out! Trạng thái hiện tại: %s",
                                attendanceContext.getCurrentState().getLifecycleState().getDescription()));
            }

            List<Double> knownEncoding = objectMapper.readValue(
                    user.getFaceEncoding(), new TypeReference<List<Double>>() {
                    });

            // Buffer 3-frame: liveness truoc, verify 1:1 sau cho tung frame,
            // majority vote >=2/3 MATCH (khong luu snapshot khi fail).
            FramesResult framesResult = verifyFrames(frames, knownEncoding);
            if (framesResult.result != FaceVerifyResult.MATCH) {
                throwFaceErrorException(framesResult.result);
            }

            Attendance savedAtt = attendanceContext.getCurrentState().handleCheckOut(attendanceContext, null);

            if (savedAtt != null) {
                attendanceService.enrichLatestLogMetadata(savedAtt.getId(), AttendanceLogEventType.CHECK_OUT,
                        parseCoordinate(gpsOut.get("lat")), parseCoordinate(gpsOut.get("lng")), null);
            }

            // Async snapshot upload - non-blocking
            if (framesResult.bestFrame != null && savedAtt != null) {
                attendanceService.uploadAndAttachSnapshotAsync(savedAtt.getId(), true, framesResult.bestFrame,
                        user.getId());
            }

            int totalMinutes = savedAtt.getWorkedMinutes() != null ? savedAtt.getWorkedMinutes() : 0;
            long hours = totalMinutes / 60;
            long mins = totalMinutes % 60;
            String resultMessage = String.format("Check-out thành công! Tổng thời gian: %d giờ %d phút.", hours, mins);

            Map<String, Object> responseData = new HashMap<>();
            responseData.put("message", resultMessage);
            responseData.put("userId", user.getId());
            responseData.put("lifecycleState", attendanceContext.getCurrentState().getLifecycleState().getCode());

            return ResponseEntity.ok(ApiResponse.success(resultMessage, responseData));
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Lỗi Server khi check-out: " + e.getMessage());
        }
    }

    @GetMapping("/verification-jobs/{jobUuid}")
    public ResponseEntity<ApiResponse<com.attendance.module.attendance.verification.VerificationDtos.VerificationJobStatusDto>> getVerificationJobStatus(
            @PathVariable("jobUuid") String jobUuid) {
        if (verificationJobRepository == null || verificationNotifier == null) {
            throw new AppException(ErrorCode.VERIFICATION_JOB_NOT_FOUND);
        }
        User user = authenticatedUserService.getCurrentUser();
        var job = verificationJobRepository.findByJobUuid(jobUuid)
                .orElseThrow(() -> new AppException(ErrorCode.VERIFICATION_JOB_NOT_FOUND));
        if (!java.util.Objects.equals(job.getUserId(), user.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xem phiên xác thực này.");
        }
        Integer workedMinutes = null;
        if (job.getAttendanceId() != null) {
            workedMinutes = attendanceRepository.findById(job.getAttendanceId())
                    .map(Attendance::getWorkedMinutes)
                    .orElse(null);
        }
        var dto = verificationNotifier.toStatusDto(job, workedMinutes);
        return ResponseEntity.ok(ApiResponse.success(dto.message(), dto));
    }

    @GetMapping("/check-status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkAttendanceStatus() {
        User user = authenticatedUserService.getCurrentUser();

        // Cố gắng tìm ca chưa check-out (có thể là ca đêm bắt đầu từ hôm qua)
        com.attendance.module.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory
                .createContextForUser(user);
        com.attendance.module.attendance.statemachine.AttendanceState currentState = attendanceContext
                .getCurrentState();
        // The current shift may be awaiting check-in even when an earlier split shift
        // on the same day is already completed.
        Optional<Attendance> attendanceOpt = Optional.ofNullable(attendanceContext.getAttendance());

        Map<String, Object> statusMap = new HashMap<>();
        java.time.format.DateTimeFormatter timeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        java.time.format.DateTimeFormatter hmFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        if (attendanceOpt.isPresent()) {
            Attendance att = attendanceOpt.get();
            statusMap.put("attendanceId", att.getId());
            statusMap.put("checkedIn", att.getCheckInTime() != null);
            statusMap.put("checkedOut", att.getCheckOutTime() != null);
            statusMap.put("status", att.getStatus());
            if (att.getCheckInTime() != null) {
                statusMap.put("checkInTime",
                        new Timestamp(att.getCheckInTime().getTime()).toLocalDateTime().format(timeFmt));
            }
            if (att.getCheckOutTime() != null) {
                statusMap.put("checkOutTime",
                        new Timestamp(att.getCheckOutTime().getTime()).toLocalDateTime().format(timeFmt));
            }
            if (att.getShift() != null) {
                statusMap.put("shiftName", att.getShift().getShiftName());
                if (att.getShift().getStartTime() != null) {
                    statusMap.put("shiftStartTime", att.getShift().getStartTime().format(hmFmt));
                }
                if (att.getShift().getEndTime() != null) {
                    statusMap.put("shiftEndTime", att.getShift().getEndTime().format(hmFmt));
                }
            }
        } else {
            statusMap.put("checkedIn", false);
            statusMap.put("checkedOut", false);
            statusMap.put("status", "NONE");
        }

        // Bổ sung State Machine Lifecycle State đồng bộ trực tiếp với Frontend
        boolean canCheckIn = currentState.canCheckIn();
        boolean outsideShiftWindow = false;
        String outsideShiftMessage = null;
        if (canCheckIn) {
            AttendanceService.CheckInWindowStatus window = attendanceService.evaluateTodayCheckInWindow(user,
                    LocalDateTime.now());
            outsideShiftWindow = window.outsideShiftWindow();
            outsideShiftMessage = window.message();
            if (outsideShiftWindow) {
                canCheckIn = false;
            }
            if (window.referenceShift() != null) {
                statusMap.put("recommendedShiftId", window.referenceShift().getId());
                if (!statusMap.containsKey("shiftId")) {
                    statusMap.put("shiftId", window.referenceShift().getId());
                }
                if (!statusMap.containsKey("shiftName")) {
                    statusMap.put("shiftName", window.referenceShift().getShiftName());
                    if (window.referenceShift().getStartTime() != null) {
                        statusMap.put("shiftStartTime", window.referenceShift().getStartTime().format(hmFmt));
                    }
                    if (window.referenceShift().getEndTime() != null) {
                        statusMap.put("shiftEndTime", window.referenceShift().getEndTime().format(hmFmt));
                    }
                }
            }
        }
        statusMap.put("lifecycleState", currentState.getLifecycleState().getCode());
        statusMap.put("canCheckIn", canCheckIn);
        statusMap.put("canCheckOut", currentState.canCheckOut());
        statusMap.put("canSubmitRemote", currentState.canSubmitRemote());
        statusMap.put("canSubmitRemoteCheckOut", currentState.canSubmitRemoteCheckOut());
        statusMap.put("outsideShiftWindow", outsideShiftWindow);
        if (outsideShiftMessage != null) {
            statusMap.put("outsideShiftMessage", outsideShiftMessage);
        }

        statusMap.put("department", user.getDepartment() != null ? user.getDepartment() : "Chưa xếp phòng");
        statusMap.put("avatar", user.getAvatarPath());

        return ResponseEntity.ok(ApiResponse.success(statusMap));
    }

    @PostMapping("/manual-checkout/{id}")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<ApiResponse<Void>> manualCheckout(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        User operator = authenticatedUserService.getCurrentUser();
        Attendance att = attendanceRepository.findById(id).orElse(null);
        if (att == null) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy bản ghi điểm danh!");
        }

        if (att.getUser() == null || !dataScopeService.canAccessUser(att.getUser().getId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED,
                    "Bạn không có quyền check-out thủ công ngoài phòng ban của mình!");
        }

        if (att.getCheckOutTime() != null) {
            throw new AppException(ErrorCode.ATTENDANCE_ALREADY_CHECKED_OUT, "Bản ghi đã được check-out từ trước!");
        }
        if (att.getCheckInTime() == null || att.getDate() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Bản ghi chưa có giờ vào ca hợp lệ để chốt giờ ra!");
        }
        if (requestGate != null) {
            requestGate.assertOpenForRequest(att.getDate().toLocalDate(), att.getDate().toLocalDate(),
                    att.getUser().getDepartmentId());
        }

        String oldValues = describeAttendance(att);
        LocalDateTime checkIn = att.getCheckInTime().toLocalDateTime();
        java.time.LocalDate workDate = att.getDate().toLocalDate();
        LocalDateTime checkOut;
        String rawTime = body != null ? body.get("checkOutTime") : null;
        if (rawTime != null && !rawTime.isBlank()) {
            try {
                java.time.LocalTime parsed = java.time.LocalTime.parse(rawTime.trim());
                checkOut = workDate.atTime(parsed);
                if (!checkOut.isAfter(checkIn)) {
                    checkOut = workDate.plusDays(1).atTime(parsed);
                }
            } catch (Exception ex) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Định dạng giờ ra không hợp lệ (HH:mm)");
            }
        } else if (att.getShift() != null && att.getShift().getEndTime() != null
                && !workDate.equals(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")))) {
            java.time.LocalTime shiftEnd = att.getShift().getEndTime();
            boolean overnight = att.getShift().getStartTime() != null && shiftEnd.isBefore(att.getShift().getStartTime());
            checkOut = (overnight ? workDate.plusDays(1) : workDate).atTime(shiftEnd);
        } else {
            checkOut = LocalDateTime.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        }

        if (!checkOut.isAfter(checkIn)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Giờ ra ca phải sau giờ vào ca!");
        }
        if (Duration.between(checkIn, checkOut).toHours() > 24) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khoảng thời gian ca vượt quá 24 giờ, vui lòng kiểm tra lại giờ ra!");
        }

        Timestamp checkOutTs = Timestamp.valueOf(checkOut);
        att.setCheckOutTime(checkOutTs);
        if (att.getShift() != null) {
            att.setWorkedMinutes(attendanceService.calculateActualWorkingMinutes(
                    checkIn, checkOut, att.getShift(), att.getUser(), att.getDate()));
            att.setOvertimeMinutes(attendanceService.calculateApprovedOvertimeMinutes(
                    att.getShift(), att.getUser(), att.getDate(), checkIn, checkOut));
            AttendanceStatus baseCheckInStatus = attendanceService.evaluateCheckInStatus(
                    att.getShift(), att.getUser(), att.getDate(), checkIn);
            att.setStatus(baseCheckInStatus);
            attendanceService.calculateAndSetCheckOutStatus(att, att.getUser(), checkOut, att.getDate());
        } else {
            att.setWorkedMinutes((int) Duration.between(checkIn, checkOut).toMinutes());
            att.setStatus(AttendanceStatus.ON_TIME);
        }

        String reason = body != null && body.get("reason") != null ? body.get("reason").trim() : "";
        String noteSuffix = "Chốt giờ ra thủ công bởi " + operator.getFullName()
                + (reason.isEmpty() ? "" : ": " + reason);
        att.setNote(noteSuffix.length() > 255 ? noteSuffix.substring(0, 255) : noteSuffix);

        attendanceRepository.save(att);
        attendanceService.recordLog(
                att.getId(),
                AttendanceLogEventType.CHECK_OUT,
                checkOutTs,
                AttendanceVerifyMethod.MANUAL,
                att.getUser() != null && att.getUser().getBranch() != null ? att.getUser().getBranch().getId() : null,
                null,
                null,
                null,
                null);

        AuditLog log = AuditLog.builder()
                .action("MANUAL_CHECKOUT")
                .entityName("Attendance")
                .entityId(att.getId())
                .performedByUserId(operator.getId())
                .performedByLabel(
                        operator.getEmail() != null && !operator.getEmail().isBlank() ? operator.getEmail() : "SYSTEM")
                .oldValues(AuditLog.normalizeJsonValue(oldValues))
                .newValues(AuditLog.normalizeJsonValue(describeAttendance(att)))
                .build();
        auditLogRepository.save(log);

        return ResponseEntity.ok(ApiResponse.successMessage("Đã chốt giờ ra ca thành công!"));
    }

    @PostMapping("/manual-mark-absent")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<ApiResponse<Void>> manualMarkAbsent(@RequestBody Map<String, Object> body) {
        if (body == null || body.get("userId") == null || body.get("shiftId") == null || body.get("workDate") == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu thông tin userId, shiftId hoặc workDate");
        }
        Long userId = Long.valueOf(body.get("userId").toString());
        Long shiftId = Long.valueOf(body.get("shiftId").toString());
        java.time.LocalDate workDate = java.time.LocalDate.parse(body.get("workDate").toString().trim());
        String reason = body.get("reason") != null ? body.get("reason").toString().trim() : "";

        User operator = authenticatedUserService.getCurrentUser();
        if (!dataScopeService.canAccessUser(userId)) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Bạn không có quyền thao tác ngoài phạm vi phòng ban của mình!");
        }
        if (!workDate.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ có thể chốt vắng mặt cho các ngày trước hôm nay");
        }
        User employee = userRepository != null
                ? userRepository.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND))
                : null;
        Shift shift = shiftRepository != null
                ? shiftRepository.findById(shiftId).orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ca làm việc"))
                : null;
        if (employee == null || shift == null) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy nhân viên hoặc ca làm việc");
        }
        if (requestGate != null) {
            requestGate.assertOpenForRequest(workDate, workDate, employee.getDepartmentId());
        }

        java.sql.Date sqlDate = java.sql.Date.valueOf(workDate);
        Optional<Attendance> existingOpt = attendanceRepository.findByUserIdAndDateAndShiftId(userId, sqlDate, shiftId);
        Attendance att;
        String oldValues = null;
        if (existingOpt.isPresent()) {
            att = existingOpt.get();
            if (att.getStatus() != AttendanceStatus.REJECTED) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Ca làm việc này đã có dữ liệu chấm công (" + att.getStatus() + "), không thể chốt vắng mặt");
            }
            oldValues = describeAttendance(att);
            att.setCheckInTime(null);
            att.setCheckOutTime(null);
            att.setWorkedMinutes(0);
            att.setOvertimeMinutes(0);
            att.setStatus(AttendanceStatus.ABSENT);
        } else {
            att = Attendance.builder()
                    .user(employee)
                    .shift(shift)
                    .date(sqlDate)
                    .status(AttendanceStatus.ABSENT)
                    .workedMinutes(0)
                    .overtimeMinutes(0)
                    .build();
        }
        String noteText = "Chốt vắng mặt bởi " + operator.getFullName() + (reason.isEmpty() ? "" : ": " + reason);
        att.setNote(noteText.length() > 255 ? noteText.substring(0, 255) : noteText);
        Attendance saved = attendanceRepository.save(att);

        auditLogRepository.save(AuditLog.builder()
                .action("MANUAL_MARK_ABSENT")
                .entityName("Attendance")
                .entityId(saved.getId())
                .performedByUserId(operator.getId())
                .performedByLabel(operator.getEmail() != null && !operator.getEmail().isBlank() ? operator.getEmail() : "SYSTEM")
                .oldValues(oldValues != null ? AuditLog.normalizeJsonValue(oldValues) : null)
                .newValues(AuditLog.normalizeJsonValue(describeAttendance(saved)))
                .build());

        return ResponseEntity.ok(ApiResponse.successMessage("Đã chốt vắng mặt thành công!"));
    }

    /** Kết quả vote nhiều frame: verdict + frame MATCH đầu tiên (làm snapshot). */
    private static class FramesResult {
        final FaceVerifyResult result;
        final String bestFrame;

        FramesResult(FaceVerifyResult result, String bestFrame) {
            this.result = result;
            this.bestFrame = bestFrame;
        }
    }

    /**
     * Trích lat/lng từ payload Object để gọi validateGps (giữ nguyên
     * LocationService).
     */
    private String validateLocationForUser(User user, Map<String, String> gps, String clientIp, String actionName) {
        return validateLocationForUser(user, null, gps, clientIp, actionName);
    }

    private String validateLocationForUser(User user, Long shiftId, Map<String, String> gps, String clientIp, String actionName) {
        if (isRemoteWithoutGpsAllowed(user, shiftId)) {
            return null;
        }
        if (user != null
                && user.getBranch() != null
                && user.getBranch().getLatitude() != null
                && user.getBranch().getLongitude() != null) {
            return locationService.validateBranchLocation(user.getBranch(), gps, clientIp, actionName);
        }
        return locationService.validateGps(gps, actionName);
    }

    private boolean isRemoteWithoutGpsAllowed(User user, Long shiftId) {
        if (effectiveDayRuleService == null || user == null) {
            return false;
        }
        java.time.LocalDate today = java.time.LocalDate.now();
        Shift shift = null;
        try {
            shift = attendanceService.getScheduledShift(user, java.sql.Date.valueOf(today), shiftId);
        } catch (Exception ignored) {
            // Fallback về quy tắc cấp ngày/chi nhánh khi chưa phân giải được ca cụ thể
        }
        return effectiveDayRuleService.resolve(user, today, shift).allowRemoteWithoutGps();
    }

    private String extractClientIp(jakarta.servlet.http.HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private Map<String, String> extractGps(Map<String, Object> payload) {
        Map<String, String> gps = new HashMap<>();
        Object lat = payload.get("lat") != null ? payload.get("lat") : payload.get("latitude");
        Object lng = payload.get("lng") != null ? payload.get("lng") : payload.get("longitude");
        Object acc = payload.get("accuracy");
        if (lat != null)
            gps.put("lat", lat.toString());
        if (lng != null)
            gps.put("lng", lng.toString());
        if (acc != null)
            gps.put("accuracy", acc.toString());
        return gps;
    }

    private Double parseCoordinate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * Trích danh sách frame: ưu tiên mảng "frames" (client mới), fallback
     * "image_base64" đơn (client cũ/testbench) để không vỡ API.
     */
    private List<String> extractFrames(Map<String, Object> payload) {
        Object f = payload.get("frames");
        if (f instanceof List) {
            List<String> out = new ArrayList<>();
            for (Object o : (List<?>) f) {
                if (o != null && !o.toString().isEmpty())
                    out.add(o.toString());
            }
            if (!out.isEmpty())
                return out;
        }
        Object single = payload.get("image_base64");
        if (single != null && !single.toString().isEmpty())
            return List.of(single.toString());
        return List.of();
    }

    /**
     * Buffer 3-frame confirm (Milestone 2 Single-Pass with Parallel Execution):
     * Verify từng frame qua route gộp /api/v1/verify.
     * Để đạt latency tối ưu, frame 0 và 1 được chạy song song (Parallel Future).
     * Majority vote — N>=3 cần >=2 MATCH, N<3 cần N/N. Early-exit: đủ MATCH thì
     * pass ngay.
     */
    private FramesResult verifyFrames(List<String> frames, List<Double> knownEncoding) {
        if (frames.isEmpty()) {
            return new FramesResult(FaceVerifyResult.NO_FACE, null);
        }
        if (frames.size() >= 3 && distinctFrameCount(frames) < 3) {
            return new FramesResult(FaceVerifyResult.SPOOF, null);
        }
        if (frames.size() == 1) {
            FaceVerifyResult r = faceAiClient.verifySinglePass(frames.get(0), knownEncoding);
            return new FramesResult(r, r == FaceVerifyResult.MATCH ? frames.get(0) : null);
        }

        // Chạy song song frame 0 và frame 1 để giảm 50% thời gian chờ
        java.util.concurrent.CompletableFuture<FaceVerifyResult> f0 = java.util.concurrent.CompletableFuture
                .supplyAsync(() -> faceAiClient.verifySinglePass(frames.get(0), knownEncoding));
        java.util.concurrent.CompletableFuture<FaceVerifyResult> f1 = java.util.concurrent.CompletableFuture
                .supplyAsync(() -> faceAiClient.verifySinglePass(frames.get(1), knownEncoding));

        try {
            FaceVerifyResult r0 = f0.get();
            FaceVerifyResult r1 = f1.get();

            int match = (r0 == FaceVerifyResult.MATCH ? 1 : 0) + (r1 == FaceVerifyResult.MATCH ? 1 : 0);
            String firstMatchFrame = r0 == FaceVerifyResult.MATCH ? frames.get(0)
                    : (r1 == FaceVerifyResult.MATCH ? frames.get(1) : null);
            FaceVerifyResult firstFailure = r0 != FaceVerifyResult.MATCH ? r0 : r1;

            FaceVerifyResult r2 = null;
            if (frames.size() > 2) {
                r2 = faceAiClient.verifySinglePass(frames.get(2), knownEncoding);
                if (r2 == FaceVerifyResult.MATCH) {
                    match++;
                    if (firstMatchFrame == null)
                        firstMatchFrame = frames.get(2);
                } else if (firstFailure == FaceVerifyResult.MATCH) {
                    firstFailure = r2;
                } else if (firstFailure == FaceVerifyResult.MISMATCH && r2 != FaceVerifyResult.MISMATCH) {
                    firstFailure = r2;
                }
            }

            int required = frames.size() >= 3 ? 2 : frames.size();
            // Một frame bị PAD xác định giả mạo phải chặn cả buffer, kể cả khi
            // hai frame còn lại MATCH (tránh majority vote bỏ qua tín hiệu spoof).
            if (r0 == FaceVerifyResult.SPOOF || r1 == FaceVerifyResult.SPOOF || r2 == FaceVerifyResult.SPOOF) {
                return new FramesResult(FaceVerifyResult.SPOOF, null);
            }
            return match >= required
                    ? new FramesResult(FaceVerifyResult.MATCH, firstMatchFrame)
                    : new FramesResult(firstFailure, null);
        } catch (Exception e) {
            return new FramesResult(FaceVerifyResult.AI_DOWN, null);
        }
    }

    private List<String> extractStringList(Map<String, Object> payload, String key) {
        if (payload == null) return List.of();
        Object raw = payload.get(key);
        if (raw instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    String s = item.toString().trim();
                    if (!s.isEmpty()) out.add(s);
                }
            }
            return out;
        }
        return List.of();
    }

    /** Static frame replay should not pass the multi-frame confirmation. */
    private int distinctFrameCount(List<String> frames) {
        return (int) frames.stream().filter(java.util.Objects::nonNull)
                .map(frame -> {
                    try {
                        return MessageDigest.getInstance("SHA-256")
                                .digest(frame.getBytes(StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        return frame.getBytes(StandardCharsets.UTF_8);
                    }
                })
                .map(java.util.Arrays::toString)
                .distinct()
                .count();
    }

    private void throwFaceErrorException(FaceVerifyResult result) {
        switch (result) {
            case NO_FACE:
                throw new AppException(ErrorCode.FACE_NOT_DETECTED,
                        "Không tìm thấy khuôn mặt trong ảnh! Vui lòng đưa mặt vào khung, đủ sáng rồi thử lại.");
            case MULTI_FACE:
                throw new AppException(ErrorCode.MULTIPLE_FACES_DETECTED,
                        "Ảnh có nhiều hơn 1 khuôn mặt! Vui lòng chỉ để 1 người trong khung rồi thử lại.");
            case OCCLUDED:
                throw new AppException(ErrorCode.FACE_NOT_DETECTED,
                        "Không đủ vùng mặt để xác thực. Vui lòng tháo khẩu trang hoặc kính che mắt, đưa mặt vào khung hình rồi thử lại.");
            case SPOOF:
                throw new AppException(ErrorCode.FACE_SPOOF_DETECTED,
                        "Phát hiện ảnh/video giả mạo! Vui lòng đưa mặt thật trước camera rồi thử lại.");
            case MISMATCH:
                throw new AppException(ErrorCode.FACE_NOT_MATCH, "Khuôn mặt không khớp với hồ sơ đăng ký!");
            case AI_DOWN:
                throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE,
                        "Hệ thống nhận diện đang bận/sự cố, vui lòng thử lại sau hoặc liên hệ quản lý!");
            default:
                throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Lỗi xác thực khuôn mặt!");
        }
    }

    private String describeAttendance(Attendance attendance) {
        if (attendance == null) {
            return null;
        }

        User user = attendance.getUser();
        return String.format(
                "Date: %s, User: %s <%s>, Status: %s, CheckIn: %s, CheckOut: %s, TotalHours: %s",
                attendance.getDate(),
                user != null ? user.getFullName() : null,
                user != null ? user.getEmail() : null,
                attendance.getStatus(),
                attendance.getCheckInTime(),
                attendance.getCheckOutTime(),
                attendance.getWorkedMinutes());
    }
}
