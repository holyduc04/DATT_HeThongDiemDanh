package com.attendance.controller;

import com.attendance.model.Attendance;
import com.attendance.model.AuditLog;
import com.attendance.model.User;
import com.attendance.repository.AttendanceRepository;
import com.attendance.service.AttendanceService;
import com.attendance.service.FaceAiClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.sql.Timestamp;
import java.time.Duration;

import java.time.LocalDateTime;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
public class CheckInController {

    @Autowired
    private FaceAiClient faceAiClient;
    @Autowired
    private AttendanceService attendanceService;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AttendanceRepository attendanceRepository;
    @Autowired
    private com.attendance.service.AuthenticatedUserService authenticatedUserService;
    @Autowired
    private com.attendance.repository.AuditLogRepository auditLogRepository;
    @Autowired
    private com.attendance.service.LocationService locationService;
    @Autowired
    private com.attendance.service.FileStorageService fileStorageService;

    @PostMapping("/face-check-in")
    public ResponseEntity<?> checkInWithFace(@RequestBody Map<String, String> payload) {
        String gpsError = locationService.validateGps(payload, "Check-in");
        if (gpsError != null) {
            return ResponseEntity.badRequest().body(gpsError);
        }

        User user = authenticatedUserService.getCurrentUser();
        String imageBase64 = payload.get("image_base64");
        if (user.getFaceEncoding() == null) {
            return ResponseEntity.badRequest().body("Tài khoản chưa đăng ký khuôn mặt!");
        }

        try {
            List<Double> knownEncoding = objectMapper.readValue(
                    user.getFaceEncoding(), new TypeReference<List<Double>>() {
                    });

            boolean isMatch = faceAiClient.verifyFace(imageBase64, knownEncoding);
            if (!isMatch) {
                return ResponseEntity.badRequest().body("Khuôn mặt không khớp!");
            }

            String snapshotPath = fileStorageService.saveSnapshot(imageBase64, "checkin", user.getId());
            java.sql.Date today = new java.sql.Date(System.currentTimeMillis());
            Optional<Attendance> optAtt = attendanceRepository.findByUserIdAndDate(user.getId(), today);

            if (optAtt.isPresent() && "TỪ CHỐI".equals(optAtt.get().getStatus())) {
                Attendance att = optAtt.get();
                attendanceService.reCheckIn(att, user, snapshotPath);
            } else {
                attendanceService.saveCheckIn(user, snapshotPath);
            }

            return ResponseEntity.ok().body("Check-in thành công!");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi Server: " + e.getMessage());
        }
    }

    @PostMapping("/face-check-out")
    public ResponseEntity<?> checkOutWithFace(@RequestBody Map<String, String> payload) {
        String gpsError = locationService.validateGps(payload, "Check-out");
        if (gpsError != null) {
            return ResponseEntity.badRequest().body(gpsError);
        }

        User user = authenticatedUserService.getCurrentUser();
        String imageBase64 = payload.get("image_base64");
        if (user.getFaceEncoding() == null) {
            return ResponseEntity.badRequest().body("Tài khoản chưa đăng ký khuôn mặt!");
        }

        try {
            List<Double> knownEncoding = objectMapper.readValue(
                    user.getFaceEncoding(), new TypeReference<List<Double>>() {
                    });

            boolean isMatch = faceAiClient.verifyFace(imageBase64, knownEncoding);
            if (!isMatch) {
                return ResponseEntity.badRequest().body("Khuôn mặt không khớp!");
            }

            String snapshotPath = fileStorageService.saveSnapshot(imageBase64, "snapshot_out", user.getId());
            String resultMessage = attendanceService.saveCheckOut(user, snapshotPath);
            return ResponseEntity.ok().body(resultMessage);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi Server: " + e.getMessage());
        }
    }

    @GetMapping("/check-status")
    public ResponseEntity<?> checkAttendanceStatus() {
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

        statusMap.put("department", user.getDepartment() != null ? user.getDepartment() : "Chưa xếp phòng");
        statusMap.put("avatar", user.getAvatarPath());

        return ResponseEntity.ok(statusMap);
    }

    @PostMapping("/manual-checkout/{id}")
    public ResponseEntity<?> manualCheckout(@PathVariable Long id) {
        try {
            User operator = authenticatedUserService.getCurrentUser();
            Attendance att = attendanceRepository.findById(id).orElse(null);
            if (att == null) {
                return ResponseEntity.badRequest().body("Không tìm thấy bản ghi!");
            }

            if ("ROLE_MANAGER".equals(operator.getRole()) && !sameDepartment(operator, att.getUser())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Bạn không có quyền check-out thủ công ngoài phòng ban của mình!");
            }

            if (att.getCheckOutTime() != null) {
                return ResponseEntity.badRequest().body("Bản ghi đã được check-out từ trước!");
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

            AuditLog log = new AuditLog();
            log.setAction("MANUAL_CHECKOUT");
            log.setEntityName("Attendance");
            log.setEntityId(att.getId());
            log.setPerformedBy(operator.getEmail());
            log.setOldValues(oldValues);
            log.setNewValues(describeAttendance(att));
            auditLogRepository.save(log);

            return ResponseEntity.ok("Đã cập nhật check-out thành công!");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi: " + e.getMessage());
        }
    }

    private boolean sameDepartment(User manager, User employee) {
        return manager != null
                && employee != null
                && manager.getDepartment() != null
                && manager.getDepartment().equals(employee.getDepartment());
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
