package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Attendance;
import com.attendance.model.AuditLog;
import com.attendance.model.User;
import com.attendance.model.ApprovalStatus;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.AuditLogRepository;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.EmailService;
import com.attendance.service.DataScopeService;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class RemoteCheckInController {

    private final AttendanceRepository attendanceRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuditLogRepository auditLogRepository;
    private final EmailService emailService;
    private final DataScopeService dataScopeService;
    private final com.attendance.statemachine.AttendanceStateFactory attendanceStateFactory;

    @PostMapping("/remote-check-in")
    public ApiResponse<Attendance> remoteCheckIn(@RequestBody Map<String, String> payload) {
        User user = authenticatedUserService.getCurrentUser();

        // State Machine Guard cho hành động gửi yêu cầu làm từ xa
        com.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
        if (!attendanceContext.getCurrentState().canSubmitRemote()) {
            throw new AppException(
                    ErrorCode.INVALID_ATTENDANCE_STATE,
                    String.format("Không thể gửi yêu cầu làm việc từ xa! Trạng thái hiện tại: %s", attendanceContext.getCurrentState().getLifecycleState().getDescription())
            );
        }
        String reason = payload.get("reason");

        java.sql.Date today = new java.sql.Date(System.currentTimeMillis());
        Optional<Attendance> existing = attendanceRepository.findByTenantIdAndUserIdAndDate(
                dataScopeService.currentTenantId(), user.getId(), today);

        if (existing.isPresent()) {
            throw new AppException(ErrorCode.ATT_ALREADY_CHECKED_IN, "Bạn đã có bản ghi điểm danh hoặc yêu cầu đang chờ duyệt trong hôm nay!");
        }

        Attendance attendance = Attendance.builder()
                .user(user)
                .date(today)
                .checkInTime(new Timestamp(System.currentTimeMillis()))
                .status(com.attendance.model.AttendanceStatus.PENDING_REMOTE)
                .note("Lý do từ xa: " + reason)
                .build();

        Attendance saved = attendanceRepository.save(attendance);
        messagingTemplate.convertAndSend("/topic/leaves",
                "🔔 Yêu cầu check-in từ xa mới từ: " + user.getFullName());

        return ApiResponse.success("Đã gửi yêu cầu làm từ xa thành công. Vui lòng chờ duyệt!", saved);
    }

    @GetMapping("/pending-remote")
    public ApiResponse<List<Attendance>> getPendingRemote() {
        User user = authenticatedUserService.getCurrentUser();
        List<Attendance> pending = attendanceRepository.findByTenantIdAndStatusOrderByDateDesc(
                dataScopeService.currentTenantId(), com.attendance.model.AttendanceStatus.PENDING_REMOTE)
                .stream()
                .filter(a -> a.getUser() != null && dataScopeService.canAccessUser(a.getUser().getId()))
                .toList();
        return ApiResponse.success(pending);
    }

    @PostMapping("/approve-remote/{id}")
    public ApiResponse<Attendance> approveRemoteCheckIn(@PathVariable Long id,
            @RequestParam(required = false) String action) {
        Attendance att = attendanceRepository.findByTenantIdAndId(dataScopeService.currentTenantId(), id)
                .orElseThrow(() -> new AppException(ErrorCode.ATT_RECORD_NOT_FOUND, "Không tìm thấy bản ghi điểm danh"));
        User approver = authenticatedUserService.getCurrentUser();
        if (att.getUser() == null || !dataScopeService.canAccessUser(att.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền duyệt yêu cầu này");
        }
        com.attendance.model.AttendanceStatus oldStatus = att.getStatus();

        if (ApprovalStatus.APPROVED.value().equalsIgnoreCase(action)) {
            att.setStatus(com.attendance.model.AttendanceStatus.REMOTE);
            att.setNote(att.getNote() + " (Đã duyệt bởi " + approver.getFullName() + ")");
        } else {
            att.setStatus(com.attendance.model.AttendanceStatus.REJECTED);
            att.setCheckInTime(null);
            att.setCheckOutTime(null);
            att.setNote(att.getNote() + " (Bị từ chối)");
        }
        Attendance saved = attendanceRepository.save(att);

        try {
            emailService.sendRemoteWorkStatusEmail(att.getUser().getEmail(), att.getUser().getFullName(), action);
        } catch (Exception e) {
            System.out.println("Lỗi gửi thông báo duyệt đơn: " + e.getMessage());
        }

        AuditLog log = AuditLog.builder()
                .action("APPROVE_REMOTE_CHECKIN")
                .entityName("Attendance")
                .entityId(att.getId())
                .performedBy(approver.getEmail())
                .oldValues("Trạng thái cũ: " + (oldStatus != null ? oldStatus.getDescription() : "N/A"))
                .newValues("Trạng thái mới: " + (att.getStatus() != null ? att.getStatus().getDescription() : "N/A"))
                .tenantId(dataScopeService.currentTenantId())
                .build();
        auditLogRepository.save(log);

        return ApiResponse.success("Xử lý yêu cầu làm từ xa thành công!", saved);
    }

}
