package com.attendance.module.attendance.controller;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.AttendanceVerifyMethod;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.attendance.statemachine.AttendanceContext;
import com.attendance.module.attendance.statemachine.AttendanceStateFactory;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.RequestCancellationReason;
import com.attendance.module.leave.service.RequestExpirationService;
import com.attendance.module.leave.service.RequestWithdrawalService;
import com.attendance.module.attendance.dto.RemoteCheckInRequest;
import com.attendance.module.attendance.dto.RemoteAttendanceResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.auth.model.User;
import com.attendance.enums.ApprovalStatus;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.auth.service.DataScopeService;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/attendance")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class RemoteCheckInController {

    private final AttendanceRepository attendanceRepository;
    private final com.attendance.module.attendance.service.AttendanceService attendanceService;
    private final AuthenticatedUserService authenticatedUserService;
    private final SimpMessagingTemplate messagingTemplate;
    private final AuditLogRepository auditLogRepository;
    private final EmailService emailService;
    private final DataScopeService dataScopeService;
    private final com.attendance.module.attendance.statemachine.AttendanceStateFactory attendanceStateFactory;
    private final com.attendance.module.attendance.service.TimesheetRequestGateService requestGate;
    private final RequestWithdrawalService requestWithdrawalService;
    private final jakarta.persistence.EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RequestExpirationService requestExpirationService;

    @PostMapping("/remote-check-in")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<RemoteAttendanceResponseDTO> remoteCheckIn(@RequestBody RemoteCheckInRequest payload) {
        User user = authenticatedUserService.getCurrentUser();

        // State Machine Guard cho hành động gửi yêu cầu làm từ xa
        com.attendance.module.attendance.statemachine.AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
        if (!attendanceContext.getCurrentState().canSubmitRemote()) {
            throw new AppException(
                    ErrorCode.INVALID_ATTENDANCE_STATE,
                    String.format("Không thể gửi yêu cầu làm việc từ xa! Trạng thái hiện tại: %s", attendanceContext.getCurrentState().getLifecycleState().getDescription())
            );
        }
        String reason = payload == null ? null : payload.reason();
        if (reason == null || reason.isBlank() || reason.trim().length() > 350) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần nêu lý do điểm danh từ xa, tối đa 350 ký tự");
        }

        java.sql.Date today = new java.sql.Date(System.currentTimeMillis());
        Long shiftId = payload == null ? null : payload.shiftId();
        com.attendance.module.schedule.model.Shift shift = attendanceService.getScheduledShift(user, today, shiftId);
        Optional<Attendance> existing = attendanceRepository.findByUserIdAndDateAndShiftIdForUpdate(
                user.getId(), today, shift.getId());

        if (existing.isPresent() && existing.get().getStatus() != AttendanceStatus.REJECTED) {
            throw new AppException(ErrorCode.ATT_ALREADY_CHECKED_IN, "Bạn đã có bản ghi điểm danh hoặc yêu cầu đang chờ duyệt trong hôm nay!");
        }

        boolean resubmission = existing.isPresent();
        Attendance attendance;
        if (resubmission) {
            attendance = existing.get();
            String previousNote = attendance.getNote();
            Timestamp previousCheckIn = attendance.getCheckInTime();
            attendance.setCheckInTime(new Timestamp(System.currentTimeMillis()));
            attendance.setCheckOutTime(null);
            attendance.setStatus(AttendanceStatus.PENDING_REMOTE);
            attendance.setNote("Lý do từ xa: " + reason.trim());
            auditLogRepository.save(AuditLog.builder()
                    .action("RESUBMIT_REMOTE_CHECKIN")
                    .entityName("Attendance")
                    .entityId(attendance.getId())
                    .performedByUserId(user.getId())
                    .performedByLabel(user.getEmail() != null && !user.getEmail().isBlank() ? user.getEmail() : "SYSTEM")
                    .oldValues(AuditLog.normalizeJsonValue("status=REJECTED; checkIn=" + previousCheckIn + "; note=" + previousNote))
                    .newValues(AuditLog.normalizeJsonValue("status=PENDING_REMOTE; checkIn=" + attendance.getCheckInTime()
                            + "; note=" + attendance.getNote()))
                    .build());
        } else {
            attendance = Attendance.builder()
                    .user(user)
                    .shift(shift)
                    .date(today)
                    .checkInTime(new Timestamp(System.currentTimeMillis()))
                    .status(AttendanceStatus.PENDING_REMOTE)
                    .note("Lý do từ xa: " + reason.trim())
                    .build();
        }

        requestGate.assertOpenForRequest(today.toLocalDate(), today.toLocalDate(), user.getDepartmentId());
        Attendance saved = attendanceRepository.save(attendance);
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        messagingTemplate.convertAndSend("/topic/remote-checkins", java.util.Map.of(
                                "type", "REMOTE_CHECKIN",
                                "title", "Yêu cầu chấm công từ xa mới",
                                "message", "Yêu cầu chấm công từ xa mới từ: " + user.getFullName()
                        ));
                    }
                });

        return ApiResponse.success(resubmission
                ? "Đã gửi lại yêu cầu làm từ xa. Vui lòng chờ duyệt!"
                : "Đã gửi yêu cầu làm từ xa thành công. Vui lòng chờ duyệt!", RemoteAttendanceResponseDTO.fromEntity(saved));
    }

    @PostMapping("/remote-check-out")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<RemoteAttendanceResponseDTO> remoteCheckOut(@RequestBody(required = false) RemoteCheckInRequest payload) {
        User user = authenticatedUserService.getCurrentUser();
        AttendanceContext attendanceContext = attendanceStateFactory.createContextForUser(user);
        if (!attendanceContext.getCurrentState().canSubmitRemoteCheckOut()) {
            throw new AppException(
                    ErrorCode.INVALID_ATTENDANCE_STATE,
                    String.format("Không thể Check-out từ xa! Trạng thái hiện tại: %s",
                            attendanceContext.getCurrentState().getLifecycleState().getDescription())
            );
        }

        Attendance currentAtt = attendanceContext.getAttendance();
        if (currentAtt == null || currentAtt.getId() == null) {
            throw new AppException(ErrorCode.ATTENDANCE_NOT_CHECKED_IN, "Không tìm thấy ca làm việc đang mở để Check-out từ xa!");
        }
        Attendance attendance = attendanceRepository.findByIdForUpdate(currentAtt.getId())
                .orElseThrow(() -> new AppException(ErrorCode.ATT_RECORD_NOT_FOUND, "Không tìm thấy bản ghi điểm danh!"));
        if (attendance.getCheckOutTime() != null) {
            throw new AppException(ErrorCode.ATTENDANCE_ALREADY_CHECKED_OUT, "Ca làm việc này đã được Check-out trước đó!");
        }

        LocalDate workDate = attendance.getDate().toLocalDate();
        requestGate.assertOpenForRequest(workDate, workDate, user.getDepartmentId());

        AttendanceStatus previousStatus = attendance.getStatus();
        String reason = payload == null ? null : payload.reason();
        boolean isOfficeInShift = previousStatus != AttendanceStatus.REMOTE && previousStatus != AttendanceStatus.PENDING_REMOTE;
        if (isOfficeInShift && (reason == null || reason.isBlank() || reason.trim().length() > 350)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần nêu lý do Check-out từ xa (tối đa 350 ký tự)");
        }
        if (reason != null && reason.trim().length() > 350) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Lý do Check-out từ xa tối đa 350 ký tự");
        }

        LocalDateTime now = LocalDateTime.now();
        attendance.setCheckOutTime(Timestamp.valueOf(now));
        LocalDateTime checkInLocal = new Timestamp(attendance.getCheckInTime().getTime()).toLocalDateTime();
        int workedMinutes = attendanceService.calculateActualWorkingMinutes(
                checkInLocal, now, attendance.getShift(), user, attendance.getDate());
        int overtimeMinutes = attendanceService.calculateApprovedOvertimeMinutes(
                attendance.getShift(), user, attendance.getDate(), checkInLocal, now);
        attendance.setWorkedMinutes(workedMinutes);
        attendance.setOvertimeMinutes(overtimeMinutes);

        String responseMessage;
        boolean notifyManagers = false;
        if (previousStatus == AttendanceStatus.REMOTE) {
            // Đã duyệt làm từ xa từ trước -> chốt hoàn tất ca luôn
            if (reason != null && !reason.isBlank()) {
                attendance.setNote(appendNote(attendance.getNote(), "Ghi chú ra ca từ xa: " + reason.trim()));
            }
            responseMessage = "Check-out từ xa thành công! Ca làm việc đã hoàn tất.";
        } else if (previousStatus == AttendanceStatus.PENDING_REMOTE) {
            // Đơn vào ca từ xa đang chờ duyệt -> giữ PENDING_REMOTE nhưng bảo toàn đủ giờ ra ca (REMOTE_PENDING_COMPLETED)
            if (reason != null && !reason.isBlank()) {
                attendance.setNote(appendNote(attendance.getNote(), "Ghi chú ra ca từ xa: " + reason.trim()));
            }
            responseMessage = "Đã ghi nhận giờ Check-out cuối ca. Đơn làm từ xa vẫn đang chờ Quản lý phê duyệt.";
        } else {
            // Đã Check-in tại VP (ON_TIME / LATE / OUT_TIME) -> chuyển chờ duyệt Check-out từ xa
            attendance.setStatus(AttendanceStatus.PENDING_REMOTE_CHECKOUT);
            attendance.setNote(appendNote(attendance.getNote(), "[Check-out từ xa] " + reason.trim()));
            responseMessage = "Đã gửi yêu cầu Check-out từ xa thành công. Vui lòng chờ Quản lý duyệt!";
            notifyManagers = true;
        }

        Attendance saved = attendanceRepository.save(attendance);
        attendanceService.recordLog(
                saved.getId(),
                AttendanceLogEventType.CHECK_OUT,
                saved.getCheckOutTime(),
                AttendanceVerifyMethod.REMOTE,
                user.getBranch() != null ? user.getBranch().getId() : null,
                null, null, null, null);

        auditLogRepository.save(AuditLog.builder()
                .action("REMOTE_CHECKOUT")
                .entityName("Attendance")
                .entityId(saved.getId())
                .performedByUserId(user.getId())
                .performedByLabel(user.getEmail() != null && !user.getEmail().isBlank() ? user.getEmail() : "SYSTEM")
                .oldValues(AuditLog.normalizeJsonValue("status=" + previousStatus + "; checkOut=null"))
                .newValues(AuditLog.normalizeJsonValue("status=" + saved.getStatus()
                        + "; checkOut=" + saved.getCheckOutTime()
                        + "; workedMinutes=" + saved.getWorkedMinutes()))
                .build());

        if (notifyManagers) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            messagingTemplate.convertAndSend("/topic/remote-checkins", java.util.Map.of(
                                    "type", "REMOTE_CHECKOUT",
                                    "title", "Yêu cầu Check-out từ xa mới",
                                    "message", "Yêu cầu Check-out từ xa mới từ: " + user.getFullName()
                            ));
                        }
                    });
        }

        return ApiResponse.success(responseMessage, RemoteAttendanceResponseDTO.fromEntity(saved));
    }

    @GetMapping("/pending-remote")
    @PreAuthorize("hasAuthority('attendance:approve_remote')")
    @Transactional(readOnly = true)
    public ApiResponse<List<RemoteAttendanceResponseDTO>> getPendingRemote() {
        User user = authenticatedUserService.getCurrentUser();
        List<Attendance> pending = attendanceRepository.findByStatusInOrderByDateDesc(
                        List.of(AttendanceStatus.PENDING_REMOTE, AttendanceStatus.PENDING_REMOTE_CHECKOUT))
                .stream()
                .filter(a -> a.getUser() != null && dataScopeService.canAccessUser(a.getUser().getId(), "attendance:approve_remote"))
                .toList();
        return ApiResponse.success(pending.stream().map(RemoteAttendanceResponseDTO::fromEntity).toList());
    }

    @PostMapping("/approve-remote/{id}")
    @PreAuthorize("hasAuthority('attendance:approve_remote')")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<RemoteAttendanceResponseDTO> approveRemoteCheckIn(@PathVariable Long id,
            @Parameter(description = "Duyệt: APPROVE; từ chối: REJECT. Hai mã APPROVED/REJECTED vẫn được chấp nhận để tương thích.",
                    schema = @Schema(allowableValues = {"APPROVE", "APPROVED", "REJECT", "REJECTED"}))
            @RequestParam(required = true) String action) {
        Attendance att = attendanceRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.ATT_RECORD_NOT_FOUND, "Không tìm thấy bản ghi điểm danh"));
        User approver = authenticatedUserService.getCurrentUser();
        if (att.getUser() == null || !dataScopeService.canAccessUser(att.getUser().getId(), "attendance:approve_remote")
                || att.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền duyệt yêu cầu này");
        }
        LocalDate date = att.getDate().toLocalDate();
        requestGate.assertOpenForRequest(date, date, att.getUser().getDepartmentId());
        entityManager.refresh(att);
        AttendanceStatus oldStatus = att.getStatus();
        if (oldStatus != AttendanceStatus.PENDING_REMOTE && oldStatus != AttendanceStatus.PENDING_REMOTE_CHECKOUT) {
            throw new AppException(ErrorCode.REQ_ALREADY_PROCESSED, "Yêu cầu từ xa đã được xử lý");
        }
        if (action == null || (!"APPROVE".equalsIgnoreCase(action) && !"APPROVED".equalsIgnoreCase(action)
                && !"REJECT".equalsIgnoreCase(action) && !"REJECTED".equalsIgnoreCase(action))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Hành động phải là APPROVE hoặc REJECT");
        }

        boolean isApprove = "APPROVE".equalsIgnoreCase(action) || ApprovalStatus.APPROVED.value().equalsIgnoreCase(action);
        boolean isPastDay = date.isBefore(LocalDate.now());

        if (oldStatus == AttendanceStatus.PENDING_REMOTE) {
            if (isApprove) {
                att.setStatus(AttendanceStatus.REMOTE);
                if (att.getCheckInTime() != null && att.getCheckOutTime() != null) {
                    LocalDateTime inLocal = new Timestamp(att.getCheckInTime().getTime()).toLocalDateTime();
                    LocalDateTime outLocal = new Timestamp(att.getCheckOutTime().getTime()).toLocalDateTime();
                    att.setWorkedMinutes(attendanceService.calculateActualWorkingMinutes(
                            inLocal, outLocal, att.getShift(), att.getUser(), att.getDate()));
                    att.setOvertimeMinutes(attendanceService.calculateApprovedOvertimeMinutes(
                            att.getShift(), att.getUser(), att.getDate(), inLocal, outLocal));
                }
                att.setNote(appendNote(att.getNote(), "(Đã duyệt bởi " + approver.getFullName() + ")"));
            } else {
                boolean pastOrCompleted = isPastDay || att.getCheckOutTime() != null;
                att.setCheckInTime(null);
                att.setCheckOutTime(null);
                att.setOvertimeMinutes(0);
                if (pastOrCompleted) {
                    // Đã qua ngày hoặc đã kết thúc ca -> chốt ABSENT để không kẹt khóa kỳ công
                    att.setStatus(AttendanceStatus.ABSENT);
                    att.setWorkedMinutes(0);
                    att.setNote(appendNote(att.getNote(), "(Từ chối làm từ xa bởi " + approver.getFullName() + " - Chốt vắng mặt)"));
                } else {
                    att.setStatus(AttendanceStatus.REJECTED);
                    att.setWorkedMinutes(null);
                    att.setNote(appendNote(att.getNote(), "(Bị từ chối bởi " + approver.getFullName() + ")"));
                }
            }
        } else {
            // oldStatus == PENDING_REMOTE_CHECKOUT (đã Check-in hợp lệ tại VP buổi sáng)
            LocalDateTime inLocal = att.getCheckInTime() != null
                    ? new Timestamp(att.getCheckInTime().getTime()).toLocalDateTime()
                    : null;
            AttendanceStatus baseCheckInStatus = resolveOfficeCheckInStatus(att, inLocal);
            if (isApprove) {
                att.setStatus(baseCheckInStatus);
                if (inLocal != null && att.getCheckOutTime() != null) {
                    LocalDateTime outLocal = new Timestamp(att.getCheckOutTime().getTime()).toLocalDateTime();
                    att.setWorkedMinutes(attendanceService.calculateActualWorkingMinutes(
                            inLocal, outLocal, att.getShift(), att.getUser(), att.getDate()));
                    att.setOvertimeMinutes(attendanceService.calculateApprovedOvertimeMinutes(
                            att.getShift(), att.getUser(), att.getDate(), inLocal, outLocal));
                    attendanceService.calculateAndSetCheckOutStatus(att, att.getUser(), outLocal, att.getDate());
                }
                att.setNote(appendNote(att.getNote(), "(Đã duyệt Check-out từ xa bởi " + approver.getFullName() + ")"));
            } else {
                // Giữ nguyên checkInTime buổi sáng, chỉ hủy phần Check-out từ xa
                att.setCheckOutTime(null);
                att.setWorkedMinutes(null);
                att.setOvertimeMinutes(0);
                if (isPastDay) {
                    att.setStatus(AttendanceStatus.FORGOT_CHECKOUT);
                    att.setNote(appendNote(att.getNote(), "(Từ chối Check-out từ xa bởi " + approver.getFullName() + " - Cần giải trình giờ ra ca)"));
                } else {
                    att.setStatus(baseCheckInStatus);
                    att.setNote(appendNote(att.getNote(), "(Từ chối Check-out từ xa bởi " + approver.getFullName() + ")"));
                }
            }
        }
        Attendance saved = attendanceRepository.save(att);
        if (oldStatus == AttendanceStatus.PENDING_REMOTE && isApprove
                && requestExpirationService != null && saved.getUser() != null && saved.getDate() != null) {
            requestExpirationService.expireAttendedPendingLeavesForUserDate(
                    saved.getUser().getId(), saved.getDate().toLocalDate());
        }

        try {
            emailService.sendRemoteWorkStatusEmail(att.getUser().getEmail(), att.getUser().getFullName(), action);
        } catch (Exception e) {
            System.out.println("Lỗi gửi thông báo duyệt đơn: " + e.getMessage());
        }

        AuditLog log = AuditLog.builder()
                .action("APPROVE_REMOTE_CHECKIN")
                .entityName("Attendance")
                .entityId(att.getId())
                .performedByUserId(approver.getId())
                .performedByLabel(approver.getEmail() != null && !approver.getEmail().isBlank() ? approver.getEmail() : "SYSTEM")
                .oldValues(AuditLog.normalizeJsonValue("Trạng thái cũ: " + (oldStatus != null ? oldStatus.getDescription() : "N/A")))
                .newValues(AuditLog.normalizeJsonValue("Trạng thái mới: " + (att.getStatus() != null ? att.getStatus().getDescription() : "N/A")))
                .build();
        auditLogRepository.save(log);

        return ApiResponse.success("Xử lý yêu cầu làm từ xa thành công!", RemoteAttendanceResponseDTO.fromEntity(saved));
    }

    @PutMapping("/remote-check-in/{id}/cancel")
    public ApiResponse<Void> cancelRemoteCheckIn(
            @PathVariable Long id,
            @RequestBody(required = false) RequestCancellationReason body) {
        User actor = authenticatedUserService.getCurrentUser();
        String reason = body != null ? body.normalizedReason() : null;
        requestWithdrawalService.cancelRemoteCheckIn(id, actor, reason);
        return ApiResponse.successMessage("Đã thu hồi yêu cầu điểm danh từ xa!");
    }

    private AttendanceStatus resolveOfficeCheckInStatus(Attendance att, LocalDateTime checkInLocal) {
        if (att.getShift() == null || checkInLocal == null) {
            return AttendanceStatus.ON_TIME;
        }
        return attendanceService.evaluateScheduledShiftCheckInStatus(att.getShift(), checkInLocal);
    }

    private static String appendNote(String existing, String addition) {
        if (addition == null || addition.isBlank()) {
            return existing;
        }
        if (existing == null || existing.isBlank()) {
            return addition.trim();
        }
        String combined = existing.trim() + " " + addition.trim();
        return combined.length() > 250 ? combined.substring(0, 250) : combined;
    }

}
