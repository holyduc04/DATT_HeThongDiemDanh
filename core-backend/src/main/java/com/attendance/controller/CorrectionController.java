package com.attendance.controller;

import com.attendance.model.Attendance;
import com.attendance.model.AttendanceCorrection;
import com.attendance.model.AuditLog;
import com.attendance.model.User;
import com.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.AuditLogRepository;
import com.attendance.service.AuthenticatedUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/corrections")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class CorrectionController {

    private final AttendanceCorrectionRepository correctionRepository;
    private final AttendanceRepository attendanceRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final com.attendance.service.AttendanceService attendanceService;

    @PostMapping("/submit")
    public ResponseEntity<?> submitCorrection(@RequestBody Map<String, String> payload) {
        try {
            User user = authenticatedUserService.getCurrentUser();
            Long attendanceId = Long.parseLong(payload.get("attendanceId"));
            String reqCheckInStr = payload.get("requestedCheckIn");
            String reqCheckOutStr = payload.get("requestedCheckOut");
            String reason = payload.get("reason");

            Attendance attendance = attendanceRepository.findById(attendanceId).orElseThrow();
            if (attendance.getUser() == null || !attendance.getUser().getId().equals(user.getId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Bạn không có quyền gửi yêu cầu sửa công cho bản ghi này!");
            }

            AttendanceCorrection correction = new AttendanceCorrection();
            correction.setUser(user);
            correction.setAttendance(attendance);
            correction.setReason(reason);

            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            LocalDateTime reqIn = null;
            LocalDateTime reqOut = null;

            if (reqCheckInStr != null && !reqCheckInStr.isEmpty()) {
                reqIn = LocalDateTime.parse(reqCheckInStr, formatter);
                correction.setRequestedCheckInTime(Timestamp.valueOf(reqIn));
            } else if (attendance.getCheckInTime() != null) {
                reqIn = attendance.getCheckInTime().toLocalDateTime();
            }

            if (reqCheckOutStr != null && !reqCheckOutStr.isEmpty()) {
                reqOut = LocalDateTime.parse(reqCheckOutStr, formatter);
                correction.setRequestedCheckOutTime(Timestamp.valueOf(reqOut));
            } else if (attendance.getCheckOutTime() != null) {
                reqOut = attendance.getCheckOutTime().toLocalDateTime();
            }

            if (reqIn != null && reqOut != null && reqIn.isAfter(reqOut)) {
                return ResponseEntity.badRequest().body("Lỗi: Giờ Check-in không thể lớn hơn giờ Check-out!");
            }

            if (reqIn != null && !reqIn.toLocalDate().equals(attendance.getDate().toLocalDate())) {
                return ResponseEntity.badRequest()
                        .body("Lỗi: Ngày Check-in yêu cầu sửa phải trùng với ngày của bản ghi gốc!");
            }

            if (reqOut != null && !reqOut.toLocalDate().equals(attendance.getDate().toLocalDate())) {
                // Cho phép qua ngày nếu ca làm việc qua đêm
                if (user.getShift() != null && user.getShift().getEndTime().isBefore(user.getShift().getStartTime())) {
                    if (!reqOut.toLocalDate().equals(attendance.getDate().toLocalDate().plusDays(1))) {
                        return ResponseEntity.badRequest()
                                .body("Lỗi: Ngày Check-out yêu cầu sửa không hợp lệ cho ca qua đêm!");
                    }
                } else {
                    return ResponseEntity.badRequest()
                            .body("Lỗi: Ngày Check-out yêu cầu sửa phải trùng với ngày của bản ghi gốc!");
                }
            }

            correctionRepository.save(correction);
            return ResponseEntity.ok("Gửi yêu cầu chỉnh sửa công thành công! Vui lòng chờ duyệt.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + e.getMessage());
        }
    }

    @PostMapping("/{correctionId}/approve")
    public ResponseEntity<?> approveCorrection(@PathVariable Long correctionId) {

        try {
            User approver = authenticatedUserService.getCurrentUser();
            AttendanceCorrection correction = correctionRepository.findById(correctionId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy yêu cầu!"));

            if (!"PENDING".equals(correction.getStatus())) {
                return ResponseEntity.badRequest().body("Yêu cầu này đã được xử lý trước đó!");
            }

            Attendance attendance = correction.getAttendance();
            if (attendance == null || attendance.getUser() == null) {
                return ResponseEntity.badRequest().body("Bản ghi chấm công không hợp lệ!");
            }

            if ("ROLE_MANAGER".equals(approver.getRole())
                    && !sameDepartment(approver, attendance.getUser())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Bạn không có quyền duyệt yêu cầu ngoài phòng ban của mình!");
            }

            String oldValues = String.format("CheckIn: %s, CheckOut: %s, TotalHours: %s",
                    attendance.getCheckInTime(), attendance.getCheckOutTime(), attendance.getTotalHours());

            if (correction.getRequestedCheckInTime() != null) {
                attendance.setCheckInTime(correction.getRequestedCheckInTime());
                attendanceService.calculateAndSetCheckInStatus(attendance, attendance.getUser(),
                        correction.getRequestedCheckInTime().toLocalDateTime(), attendance.getDate());
            }
            if (correction.getRequestedCheckOutTime() != null) {
                attendance.setCheckOutTime(correction.getRequestedCheckOutTime());
                attendanceService.calculateAndSetCheckOutStatus(attendance, attendance.getUser(),
                        correction.getRequestedCheckOutTime().toLocalDateTime(), attendance.getDate());
            }

            if (attendance.getCheckInTime() != null && attendance.getCheckOutTime() != null) {
                LocalDateTime in = attendance.getCheckInTime().toLocalDateTime();
                LocalDateTime out = attendance.getCheckOutTime().toLocalDateTime();
                com.attendance.model.Shift effectiveShift = attendanceService.getEffectiveShift(attendance.getUser(), attendance.getDate());
                int totalMinutes = attendanceService.calculateActualWorkingMinutes(in, out, effectiveShift, attendance.getUser(), attendance.getDate());
                attendance.setTotalHours(totalMinutes);
            }

            attendance.setNote(
                    "Đã được chỉnh sửa công bởi " + approver.getFullName() + ". Lý do: " + correction.getReason());
            attendanceRepository.save(attendance);

            correction.setStatus("APPROVED");
            correction.setApprover(approver);
            correctionRepository.save(correction);

            String newValues = String.format("CheckIn: %s, CheckOut: %s, TotalHours: %s",
                    attendance.getCheckInTime(), attendance.getCheckOutTime(), attendance.getTotalHours());

            AuditLog log = new AuditLog();
            log.setAction("APPROVE_TIME_CORRECTION");
            log.setEntityName("Attendance");
            log.setEntityId(attendance.getId());
            log.setPerformedBy(approver.getEmail());
            log.setOldValues(oldValues);
            log.setNewValues(newValues);
            auditLogRepository.save(log);

            return ResponseEntity.ok("Duyệt sửa công thành công. Dữ liệu đã được lưu vết!");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi xử lý: " + e.getMessage());
        }
    }

    @PostMapping("/{correctionId}/reject")
    public ResponseEntity<?> rejectCorrection(@PathVariable Long correctionId) {
        try {
            User approver = authenticatedUserService.getCurrentUser();
            AttendanceCorrection correction = correctionRepository.findById(correctionId)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy yêu cầu!"));

            if (!"PENDING".equals(correction.getStatus())) {
                return ResponseEntity.badRequest().body("Yêu cầu này đã được xử lý trước đó!");
            }

            Attendance attendance = correction.getAttendance();
            if (attendance == null || attendance.getUser() == null) {
                return ResponseEntity.badRequest().body("Bản ghi chấm công không hợp lệ!");
            }

            if ("ROLE_MANAGER".equals(approver.getRole())
                    && !sameDepartment(approver, attendance.getUser())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Bạn không có quyền từ chối yêu cầu ngoài phòng ban của mình!");
            }

            correction.setStatus("REJECTED");
            correction.setApprover(approver);
            correctionRepository.save(correction);

            return ResponseEntity.ok("Đã từ chối yêu cầu sửa công!");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi xử lý: " + e.getMessage());
        }
    }

    @GetMapping("/my-requests")
    public ResponseEntity<?> getMyCorrections() {
        User user = authenticatedUserService.getCurrentUser();
        return ResponseEntity.ok(correctionRepository.findByUserIdOrderByCreatedAtDesc(user.getId()));
    }

    @GetMapping("/pending")
    public ResponseEntity<?> getPendingCorrections() {
        User user = authenticatedUserService.getCurrentUser();
        if ("ROLE_MANAGER".equals(user.getRole())) {
            return ResponseEntity.ok(correctionRepository.findByStatusOrderByCreatedAtDesc("PENDING")
                    .stream()
                    .filter(c -> c.getAttendance() != null
                            && c.getAttendance().getUser() != null
                            && sameDepartment(user, c.getAttendance().getUser()))
                    .toList());
        }
        return ResponseEntity.ok(correctionRepository.findByStatusOrderByCreatedAtDesc("PENDING"));
    }

    private boolean sameDepartment(User manager, User employee) {
        return manager.getDepartment() != null
                && manager.getDepartment().equals(employee.getDepartment());
    }
}
