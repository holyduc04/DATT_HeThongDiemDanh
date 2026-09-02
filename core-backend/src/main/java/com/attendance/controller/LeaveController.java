package com.attendance.controller;

import com.attendance.dto.LeaveRequestDTO;
import com.attendance.model.Attendance;
import com.attendance.model.LeaveRequest;
import com.attendance.model.User;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.LeaveRequestRepository;
import com.attendance.service.AuditLogService;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.WorkingDayService;
import com.attendance.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/leaves")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class LeaveController {

    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceRepository attendanceRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuthenticatedUserService authenticatedUserService;
    private final AuditLogService auditLogService;
    private final WorkingDayService workingDayService;
    private final com.attendance.repository.UserRepository userRepository;
    private final FileStorageService fileStorageService;

    @PostMapping("/submit")
    public ResponseEntity<?> submitLeaveRequest(
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam("type") String type,
            @RequestParam("startDate") String startDate,
            @RequestParam("endDate") String endDate,
            @RequestParam("reason") String reason,
            @RequestParam(value = "file", required = false) org.springframework.web.multipart.MultipartFile file) {

        try {
            User user = authenticatedUserService.getCurrentUser();

            java.sql.Date sqlStartDate = java.sql.Date.valueOf(startDate);
            java.sql.Date sqlEndDate = java.sql.Date.valueOf(endDate);

            if (sqlStartDate.after(sqlEndDate)) {
                return ResponseEntity.badRequest().body("Lỗi: Ngày bắt đầu không thể lớn hơn ngày kết thúc!");
            }

            long overlappingCount = leaveRequestRepository.countOverlappingRequests(user.getId(), sqlStartDate, sqlEndDate);
            if (overlappingCount > 0) {
                return ResponseEntity.badRequest().body("Lỗi: Bạn đã có đơn xin nghỉ phép/OT trùng lặp trong khoảng thời gian này!");
            }

            if ("NGHI_PHEP".equals(type)) {
                long daysOff = 0;
                LocalDate temp = sqlStartDate.toLocalDate();
                LocalDate end = sqlEndDate.toLocalDate();
                while (!temp.isAfter(end)) {
                    if (workingDayService.isWorkingDay(temp)) {
                        daysOff++;
                    }
                    temp = temp.plusDays(1);
                }
                if (user.getLeaveBalance() != null && user.getLeaveBalance() < daysOff) {
                    return ResponseEntity.badRequest().body("Lỗi: Bạn chỉ còn " + user.getLeaveBalance() + " ngày phép, không đủ để xin nghỉ " + daysOff + " ngày!");
                }
            }

            LeaveRequest request = new LeaveRequest();
            request.setUser(user);
            request.setType(type);
            request.setStartDate(sqlStartDate);
            request.setEndDate(sqlEndDate);
            request.setReason(reason);

            if (file != null && !file.isEmpty()) {
                String secureUrl = fileStorageService.uploadFile(file, "leave_doc", user.getId());
                request.setAttachmentPath(secureUrl);
            }

            LeaveRequest saved = leaveRequestRepository.save(request);

            String thongBao = "🔔 Có đơn " + (type.equals("NGHI_PHEP") ? "xin nghỉ phép" : "xin làm OT")
                    + " mới từ: " + user.getFullName();
            messagingTemplate.convertAndSend("/topic/leaves", thongBao);
            return ResponseEntity.ok(LeaveRequestDTO.fromEntity(saved));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.badRequest().body("Lỗi: " + e.getMessage());
        }
    }

    @GetMapping("/my-requests")
    public ResponseEntity<?> getMyRequests() {
        User user = authenticatedUserService.getCurrentUser();
        List<LeaveRequestDTO> list = leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream().map(LeaveRequestDTO::fromEntity).collect(Collectors.toList());
        return ResponseEntity.ok(list);
    }

    @GetMapping("/all")
    public ResponseEntity<?> getAllRequests() {
        User user = authenticatedUserService.getCurrentUser();
        List<LeaveRequest> requests = leaveRequestRepository.findAllByOrderByCreatedAtDesc();

        if ("ROLE_MANAGER".equals(user.getRole())) {
            requests = requests.stream()
                    .filter(r -> r.getUser() != null && sameDepartment(user, r.getUser()))
                    .toList();
        }

        List<LeaveRequestDTO> list = requests.stream().map(LeaveRequestDTO::fromEntity).collect(Collectors.toList());
        return ResponseEntity.ok(list);
    }

    @PutMapping("/{id}/status")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> updateStatus(@PathVariable Long id, @RequestBody Map<String, String> payload) {
        try {
            User approver = authenticatedUserService.getCurrentUser();
            String newStatus = payload.get("status");
            LeaveRequest leave = leaveRequestRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Không tìm thấy đơn này"));

            if ("ROLE_MANAGER".equals(approver.getRole()) && !sameDepartment(approver, leave.getUser())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body("Bạn không có quyền duyệt đơn ngoài phòng ban của mình!");
            }

            if (!leave.getStatus().equals("PENDING")) {
                return ResponseEntity.badRequest().body("Đơn này đã được xử lý trước đó!");
            }

            String oldValues = describeLeave(leave);

            if (newStatus.equals("APPROVED") && leave.getType().equals("NGHI_PHEP")) {
                LocalDate start = leave.getStartDate().toLocalDate();
                LocalDate end = leave.getEndDate().toLocalDate();

                long daysOff = 0;
                LocalDate temp = start;
                while (!temp.isAfter(end)) {
                    if (workingDayService.isWorkingDay(temp)) {
                        daysOff++;
                    }
                    temp = temp.plusDays(1);
                }

                User employee = leave.getUser();
                if (employee.getLeaveBalance() != null) {
                    if (employee.getLeaveBalance() < daysOff) {
                        return ResponseEntity.badRequest().body("Lỗi: Quỹ phép của nhân viên không đủ (Chỉ còn " + employee.getLeaveBalance() + " ngày).");
                    }
                    employee.setLeaveBalance(employee.getLeaveBalance() - (int)daysOff);
                    userRepository.save(employee);
                }

                temp = start;
                while (!temp.isAfter(end)) {
                    if (workingDayService.isWorkingDay(temp)) {
                        java.sql.Date loopDate = java.sql.Date.valueOf(temp);
                        Optional<Attendance> existing = attendanceRepository.findByUserIdAndDate(employee.getId(), loopDate);

                        if (existing.isEmpty()) {
                            Attendance autoLog = new Attendance();
                            autoLog.setUser(employee);
                            autoLog.setDate(loopDate);
                            autoLog.setStatus("CÓ PHÉP");
                            autoLog.setNote("Nghỉ phép: " + leave.getReason());
                            attendanceRepository.save(autoLog);
                        }
                    }
                    temp = temp.plusDays(1);
                }
            }

            leave.setStatus(newStatus);
            leaveRequestRepository.save(leave);

            auditLogService.record(
                    "UPDATE_LEAVE_STATUS",
                    "LeaveRequest",
                    leave.getId(),
                    approver,
                    oldValues,
                    describeLeave(leave));

            return ResponseEntity.ok("Cập nhật trạng thái thành công!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi xử lý: " + e.getMessage());
        }
    }

    private boolean sameDepartment(User manager, User employee) {
        return manager.getDepartment() != null
                && manager.getDepartment().equals(employee.getDepartment());
    }

    private String describeLeave(LeaveRequest leave) {
        if (leave == null) {
            return null;
        }

        User user = leave.getUser();
        return String.format(
                "Type: %s, Status: %s, User: %s <%s>, StartDate: %s, EndDate: %s, Reason: %s",
                leave.getType(),
                leave.getStatus(),
                user != null ? user.getFullName() : null,
                user != null ? user.getEmail() : null,
                leave.getStartDate(),
                leave.getEndDate(),
                leave.getReason());
    }
}
