package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Attendance;
import com.attendance.model.AuditLog;
import com.attendance.model.User;
import com.attendance.repository.AttendanceRepository;
import com.attendance.service.AttendanceService;
import com.attendance.service.FaceAiClient;
import com.attendance.service.DataScopeService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.Duration;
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
    private final com.attendance.service.AuthenticatedUserService authenticatedUserService;
    private final com.attendance.repository.AuditLogRepository auditLogRepository;
    private final com.attendance.service.LocationService locationService;
    private final com.attendance.service.FileStorageService fileStorageService;
    private final DataScopeService dataScopeService;
    private final com.attendance.statemachine.AttendanceStateFactory attendanceStateFactory;

    @PostMapping("/face-check-in")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkInWithFace(@RequestBody Map<String, Object> payload) {
        String gpsError = locationService.validateGps(extractGps(payload), "Check-in");
        if (gpsError != null) {
            throw new AppException(ErrorCode.OUT_OF_GEOFENCE, gpsError);
        }

        User user = authenticatedUserService.getCurrentUser();
        List<String> frames = extractFrames(payload);
        if (frames.isEmpty()) {
            throw new AppException(ErrorCode.FACE_IMAGE_MISSING);
        }
        if (user.getFaceEncoding() == null) {
            throw new AppException(ErrorCode.FACE_NOT_REGISTERED);
        }

        try {
            // Guard kiểm tra State Machine hợp lệ trước khi gọi AI và cập nhật DB
            com.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
            if (!attendanceContext.getCurrentState().canCheckIn()) {
                throw new AppException(
                        ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-in! Trạng thái hiện tại: %s", attendanceContext.getCurrentState().getLifecycleState().getDescription())
                );
            }

            List<Double> knownEncoding = objectMapper.readValue(
                    user.getFaceEncoding(), new TypeReference<List<Double>>() {
                    });

            // Buffer 3-frame: liveness truoc, verify 1:1 sau cho tung frame,
            // majority vote >=2/3 MATCH (khong luu snapshot khi fail).
            FramesResult framesResult = verifyFrames(frames, knownEncoding);
            if (framesResult.result != FaceAiClient.FaceVerifyResult.MATCH) {
                throwFaceErrorException(framesResult.result);
            }

            java.sql.Date today = new java.sql.Date(System.currentTimeMillis());
            Optional<Attendance> optAtt = attendanceRepository.findByUserIdAndDate(user.getId(), today);

            Attendance savedAtt;
            if (optAtt.isPresent() && "TỪ CHỐI".equals(optAtt.get().getStatus())) {
                Attendance att = optAtt.get();
                savedAtt = attendanceService.reCheckIn(att, user, null);
            } else {
                savedAtt = attendanceContext.getCurrentState().handleCheckIn(attendanceContext, null);
            }

            // Async snapshot upload - non-blocking for client response (<100ms)
            if (framesResult.bestFrame != null && savedAtt != null) {
                attendanceService.uploadAndAttachSnapshotAsync(savedAtt.getId(), false, framesResult.bestFrame, user.getId());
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
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkOutWithFace(@RequestBody Map<String, Object> payload) {
        String gpsError = locationService.validateGps(extractGps(payload), "Check-out");
        if (gpsError != null) {
            throw new AppException(ErrorCode.OUT_OF_GEOFENCE, gpsError);
        }

        User user = authenticatedUserService.getCurrentUser();
        List<String> frames = extractFrames(payload);
        if (frames.isEmpty()) {
            throw new AppException(ErrorCode.FACE_IMAGE_MISSING);
        }
        if (user.getFaceEncoding() == null) {
            throw new AppException(ErrorCode.FACE_NOT_REGISTERED);
        }

        try {
            // Guard kiểm tra State Machine hợp lệ trước khi gọi AI và cập nhật DB
            com.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
            if (!attendanceContext.getCurrentState().canCheckOut()) {
                throw new AppException(
                        ErrorCode.INVALID_ATTENDANCE_STATE,
                        String.format("Không thể Check-out! Trạng thái hiện tại: %s", attendanceContext.getCurrentState().getLifecycleState().getDescription())
                );
            }

            List<Double> knownEncoding = objectMapper.readValue(
                    user.getFaceEncoding(), new TypeReference<List<Double>>() {
                    });

            // Buffer 3-frame: liveness truoc, verify 1:1 sau cho tung frame,
            // majority vote >=2/3 MATCH (khong luu snapshot khi fail).
            FramesResult framesResult = verifyFrames(frames, knownEncoding);
            if (framesResult.result != FaceAiClient.FaceVerifyResult.MATCH) {
                throwFaceErrorException(framesResult.result);
            }

            Attendance savedAtt = attendanceContext.getCurrentState().handleCheckOut(attendanceContext, null);

            // Async snapshot upload - non-blocking
            if (framesResult.bestFrame != null && savedAtt != null) {
                attendanceService.uploadAndAttachSnapshotAsync(savedAtt.getId(), true, framesResult.bestFrame, user.getId());
            }

            int totalMinutes = savedAtt.getTotalHours() != null ? savedAtt.getTotalHours() : 0;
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

    @GetMapping("/check-status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkAttendanceStatus() {
        User user = authenticatedUserService.getCurrentUser();

        // Cố gắng tìm ca chưa check-out (có thể là ca đêm bắt đầu từ hôm qua)
        Optional<Attendance> activeOpt = attendanceRepository.findActiveCheckInForCheckOut(user.getId());
        Optional<Attendance> attendanceOpt;
        if (activeOpt.isPresent()) {
            attendanceOpt = activeOpt;
        } else {
            // Nếu không có ca đang mở, thì lấy ca của ngày hôm nay (có thể đã checkout hoặc chưa có)
            attendanceOpt = attendanceService.getTodayAttendance(user);
        }

        com.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
        com.attendance.statemachine.AttendanceState currentState = attendanceContext.getCurrentState();

        Map<String, Object> statusMap = new HashMap<>();
        if (attendanceOpt.isPresent()) {
            Attendance att = attendanceOpt.get();
            statusMap.put("checkedIn", att.getCheckInTime() != null);
            statusMap.put("checkedOut", att.getCheckOutTime() != null);
            statusMap.put("status", att.getStatus());
        } else {
            statusMap.put("checkedIn", false);
            statusMap.put("checkedOut", false);
            statusMap.put("status", "NONE");
        }

        // Bổ sung State Machine Lifecycle State đồng bộ trực tiếp với Frontend
        statusMap.put("lifecycleState", currentState.getLifecycleState().getCode());
        statusMap.put("canCheckIn", currentState.canCheckIn());
        statusMap.put("canCheckOut", currentState.canCheckOut());
        statusMap.put("canSubmitRemote", currentState.canSubmitRemote());

        statusMap.put("department", user.getDepartment() != null ? user.getDepartment() : "Chưa xếp phòng");
        statusMap.put("avatar", user.getAvatarPath());

        return ResponseEntity.ok(ApiResponse.success(statusMap));
    }

    @PostMapping("/manual-checkout/{id}")
    public ResponseEntity<ApiResponse<Void>> manualCheckout(@PathVariable Long id) {
        User operator = authenticatedUserService.getCurrentUser();
        Attendance att = attendanceRepository.findByTenantIdAndId(dataScopeService.currentTenantId(), id).orElse(null);
        if (att == null) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy bản ghi điểm danh!");
        }

        if (att.getUser() == null || !dataScopeService.canAccessUser(att.getUser().getId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Bạn không có quyền check-out thủ công ngoài phòng ban của mình!");
        }

        if (att.getCheckOutTime() != null) {
            throw new AppException(ErrorCode.ATTENDANCE_ALREADY_CHECKED_OUT, "Bản ghi đã được check-out từ trước!");
        }

        String oldValues = describeAttendance(att);
        Timestamp now = new Timestamp(System.currentTimeMillis());
        att.setCheckOutTime(now);

        if (att.getCheckInTime() != null) {
            LocalDateTime checkIn = att.getCheckInTime().toLocalDateTime();
            LocalDateTime checkOut = now.toLocalDateTime();
            Duration duration = Duration.between(checkIn, checkOut);
            att.setTotalHours((int) duration.toMinutes());
        }

        attendanceRepository.save(att);

        AuditLog log = AuditLog.builder()
                .action("MANUAL_CHECKOUT")
                .entityName("Attendance")
                .entityId(att.getId())
                .performedBy(operator.getEmail())
                .oldValues(oldValues)
                .newValues(describeAttendance(att))
                .tenantId(dataScopeService.currentTenantId())
                .build();
        auditLogRepository.save(log);

        return ResponseEntity.ok(ApiResponse.successMessage("Đã cập nhật check-out thành công!"));
    }

    /** Kết quả vote nhiều frame: verdict + frame MATCH đầu tiên (làm snapshot). */
    private static class FramesResult {
        final FaceAiClient.FaceVerifyResult result;
        final String bestFrame;

        FramesResult(FaceAiClient.FaceVerifyResult result, String bestFrame) {
            this.result = result;
            this.bestFrame = bestFrame;
        }
    }

    /** Trích lat/lng từ payload Object để gọi validateGps (giữ nguyên LocationService). */
    private Map<String, String> extractGps(Map<String, Object> payload) {
        Map<String, String> gps = new HashMap<>();
        Object lat = payload.get("lat");
        Object lng = payload.get("lng");
        if (lat != null) gps.put("lat", lat.toString());
        if (lng != null) gps.put("lng", lng.toString());
        return gps;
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
                if (o != null && !o.toString().isEmpty()) out.add(o.toString());
            }
            if (!out.isEmpty()) return out;
        }
        Object single = payload.get("image_base64");
        if (single != null && !single.toString().isEmpty()) return List.of(single.toString());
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
            return new FramesResult(FaceAiClient.FaceVerifyResult.NO_FACE, null);
        }
        if (frames.size() == 1) {
            FaceAiClient.FaceVerifyResult r = faceAiClient.verifySinglePass(frames.get(0), knownEncoding);
            return new FramesResult(r, r == FaceAiClient.FaceVerifyResult.MATCH ? frames.get(0) : null);
        }

        // Chạy song song frame 0 và frame 1 để giảm 50% thời gian chờ
        java.util.concurrent.CompletableFuture<FaceAiClient.FaceVerifyResult> f0 =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> faceAiClient.verifySinglePass(frames.get(0), knownEncoding));
        java.util.concurrent.CompletableFuture<FaceAiClient.FaceVerifyResult> f1 =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> faceAiClient.verifySinglePass(frames.get(1), knownEncoding));

        try {
            FaceAiClient.FaceVerifyResult r0 = f0.get();
            FaceAiClient.FaceVerifyResult r1 = f1.get();

            if (r0 == FaceAiClient.FaceVerifyResult.MATCH && r1 == FaceAiClient.FaceVerifyResult.MATCH) {
                return new FramesResult(FaceAiClient.FaceVerifyResult.MATCH, frames.get(0));
            }

            int match = (r0 == FaceAiClient.FaceVerifyResult.MATCH ? 1 : 0) + (r1 == FaceAiClient.FaceVerifyResult.MATCH ? 1 : 0);
            String firstMatchFrame = r0 == FaceAiClient.FaceVerifyResult.MATCH ? frames.get(0) : (r1 == FaceAiClient.FaceVerifyResult.MATCH ? frames.get(1) : null);
            FaceAiClient.FaceVerifyResult firstFailure = r0 != FaceAiClient.FaceVerifyResult.MATCH ? r0 : r1;

            if (frames.size() > 2 && match == 1) {
                // Chỉ cần check frame thứ 3 khi tỷ số đang là 1 match / 1 fail
                FaceAiClient.FaceVerifyResult r2 = faceAiClient.verifySinglePass(frames.get(2), knownEncoding);
                if (r2 == FaceAiClient.FaceVerifyResult.MATCH) {
                    return new FramesResult(FaceAiClient.FaceVerifyResult.MATCH, firstMatchFrame != null ? firstMatchFrame : frames.get(2));
                } else {
                    return new FramesResult(r2, null);
                }
            }

            int required = frames.size() >= 3 ? 2 : frames.size();
            return match >= required
                    ? new FramesResult(FaceAiClient.FaceVerifyResult.MATCH, firstMatchFrame)
                    : new FramesResult(firstFailure, null);
        } catch (Exception e) {
            return new FramesResult(FaceAiClient.FaceVerifyResult.AI_DOWN, null);
        }
    }

    private void throwFaceErrorException(FaceAiClient.FaceVerifyResult result) {
        switch (result) {
            case NO_FACE:
                throw new AppException(ErrorCode.FACE_NOT_DETECTED, "Không tìm thấy khuôn mặt trong ảnh! Vui lòng đưa mặt vào khung, đủ sáng rồi thử lại.");
            case MULTI_FACE:
                throw new AppException(ErrorCode.MULTIPLE_FACES_DETECTED, "Ảnh có nhiều hơn 1 khuôn mặt! Vui lòng chỉ để 1 người trong khung rồi thử lại.");
            case OCCLUDED:
                throw new AppException(ErrorCode.FACE_SPOOF_DETECTED, "Khuôn mặt đang bị che (khẩu trang/kính râm/tay che)! Vui lòng bỏ ra, đưa mặt vào khung rồi thử lại.");
            case SPOOF:
                throw new AppException(ErrorCode.FACE_SPOOF_DETECTED, "Phát hiện ảnh/video giả mạo! Vui lòng đưa mặt thật trước camera rồi thử lại.");
            case MISMATCH:
                throw new AppException(ErrorCode.FACE_NOT_MATCH, "Khuôn mặt không khớp với hồ sơ đăng ký!");
            case AI_DOWN:
                throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE, "Hệ thống nhận diện đang bận/sự cố, vui lòng thử lại sau hoặc liên hệ quản lý!");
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
                attendance.getTotalHours());
    }
}
