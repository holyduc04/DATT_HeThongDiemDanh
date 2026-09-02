package com.attendance.controller;

import com.attendance.model.Attendance;
import com.attendance.model.AuditLog;
import com.attendance.model.User;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.AuditLogRepository;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.EmailService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
public class RemoteCheckInController {

    @Autowired
    private AttendanceRepository attendanceRepository;
    @Autowired
    private AuthenticatedUserService authenticatedUserService;
    @Autowired
    private SimpMessagingTemplate messagingTemplate;
    @Autowired
    private AuditLogRepository auditLogRepository;
    @Autowired
    private EmailService emailService;

    @PostMapping("/remote-check-in")
    public ResponseEntity<?> remoteCheckIn(@RequestBody Map<String, String> payload) {
        try {
            User user = authenticatedUserService.getCurrentUser();
            String reason = payload.get("reason");

            java.sql.Date today = new java.sql.Date(System.currentTimeMillis());
            Optional<Attendance> existing = attendanceRepository.findByUserIdAndDate(user.getId(), today);

            if (existing.isPresent()) {
                return ResponseEntity.badRequest().body("Bạn đã có bản ghi điểm danh hoặc yêu cầu đang chờ duyệt trong hôm nay!");
            }

            Attendance attendance = new Attendance();
            attendance.setUser(user);
            attendance.setDate(today);
            attendance.setCheckInTime(new Timestamp(System.currentTimeMillis()));
            attendance.setStatus("CHỜ DUYỆT TỪ XA");
            attendance.setNote("Lý do từ xa: " + reason);

            attendanceRepository.save(attendance);
            messagingTemplate.convertAndSend("/topic/leaves",
                    "🔔 Yêu cầu check-in từ xa mới từ: " + user.getFullName());

            return ResponseEntity.ok("Đã gửi yêu cầu làm từ xa thành công. Vui lòng chờ duyệt!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + e.getMessage());
        }
    }

    @GetMapping("/pending-remote")
    public ResponseEntity<?> getPendingRemote() {
        User user = authenticatedUserService.getCurrentUser();
        List<Attendance> pending = attendanceRepository.findByStatusOrderByDateDesc("CHỜ DUYỆT TỪ XA");
        if ("ROLE_MANAGER".equals(user.getRole())) {
            pending = pending.stream()
                    .filter(a -> sameDepartment(user, a.getUser()))
                    .toList();
        }
        return ResponseEntity.ok(pending);
    }

    @PostMapping("/approve-remote/{id}")
    public ResponseEntity<?> approveRemoteCheckIn(@PathVariable Long id,
            @RequestParam(required = false) String action) {
        try {
            Attendance att = attendanceRepository.findById(id).orElseThrow();
            User approver = authenticatedUserService.getCurrentUser();
            if ("ROLE_MANAGER".equals(approver.getRole()) && !sameDepartment(approver, att.getUser())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Bạn không có quyền duyệt yêu cầu ngoài phòng ban của mình!");
            }
            String oldStatus = att.getStatus();

            if ("APPROVED".equals(action)) {
                att.setStatus("LÀM TỪ XA");
                att.setNote(att.getNote() + " (Đã duyệt bởi " + approver.getFullName() + ")");
            } else {
                att.setStatus("TỪ CHỐI");
                att.setCheckInTime(null);
                att.setCheckOutTime(null);
                att.setNote(att.getNote() + " (Bị từ chối)");
            }
            attendanceRepository.save(att);

            try {
                emailService.sendRemoteWorkStatusEmail(att.getUser().getEmail(), att.getUser().getFullName(), action);
            } catch (Exception e) {
                System.out.println("Lỗi gửi thông báo duyệt đơn: " + e.getMessage());
            }

            AuditLog log = new AuditLog();
            log.setAction("APPROVE_REMOTE_CHECKIN");
            log.setEntityName("Attendance");
            log.setEntityId(att.getId());
            log.setPerformedBy(approver.getEmail());
            log.setOldValues("Trạng thái cũ: " + oldStatus);
            log.setNewValues("Trạng thái mới: " + att.getStatus());
            auditLogRepository.save(log);

            return ResponseEntity.ok("Xử lý yêu cầu làm từ xa thành công!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + e.getMessage());
        }
    }

    private boolean sameDepartment(User manager, User employee) {
        return manager != null
                && employee != null
                && manager.getDepartment() != null
                && manager.getDepartment().equals(employee.getDepartment());
    }
}
