package com.attendance.module.leave.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.dto.AttendanceCorrectionResponseDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.dto.LeaveRequestDTO;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.dto.ShiftChangeRequestDTO;
import com.attendance.module.system.service.AuditLogService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Dịch vụ tập trung xử lý thu hồi các đơn tự phục vụ đang chờ duyệt,
 * dùng chung cho REST Controllers và Chatbot ActionExecutionPort.
 */
@Service
@RequiredArgsConstructor
public class RequestWithdrawalService {

    private static final List<EmployeeRequestType> LEAVE_AND_OT =
            List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME);

    private final EmployeeRequestRepository employeeRequestRepository;
    private final AttendanceRepository attendanceRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final UserRepository userRepository;
    private final ApprovalDecisionRepository approvalDecisionRepository;
    private final AuditLogService auditLogService;
    private final TimesheetRequestGateService requestGate;
    private final LateRequestIntakeService lateRequestIntakeService;
    private final EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.attendance.service.AttendanceService attendanceService;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ShiftChangeRequestDTO cancelShiftChange(Long requestId, User actor, String reason) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        EmployeeRequest request = employeeRequestRepository
                .findByIdAndRequestType(requestId, EmployeeRequestType.SHIFT_CHANGE)
                .orElseThrow(() -> new AppException(ErrorCode.SHIFT_REQUEST_NOT_FOUND, "Không tìm thấy yêu cầu đổi ca!"));

        if (request.getUser() == null || !request.getUser().getId().equals(actor.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ người gửi mới được thu hồi đơn đổi ca này");
        }

        EmployeeRequestPayload.ShiftChangePayload shiftPayload =
                EmployeeRequestPayload.parseShiftChange(request.getPayloadJson());
        LocalDate targetDate = request.getStartDate().toLocalDate();
        requestGate.assertOpenForRequest(targetDate, targetDate, request.getUser().getDepartmentId());
        if (shiftPayload.targetUserId() != null) {
            userRepository.findById(shiftPayload.targetUserId()).ifPresent(targetUser -> {
                if (!Objects.equals(request.getUser().getDepartmentId(), targetUser.getDepartmentId())) {
                    requestGate.assertOpenForRequest(targetDate, targetDate, targetUser.getDepartmentId());
                }
            });
        }

        entityManager.refresh(request);
        entityManager.lock(request, LockModeType.PESSIMISTIC_WRITE);
        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED, "Chỉ có thể thu hồi đơn đổi ca đang chờ xử lý");
        }

        String cleanReason = trimReason(reason);
        request.setStatus(ApprovalStatus.CANCELLED);
        if (cleanReason != null) {
            request.setPayloadJson(EmployeeRequestPayload.toJson(shiftPayload.withRejection(actor, "Người gửi thu hồi: " + cleanReason)));
        }
        EmployeeRequest saved = employeeRequestRepository.save(request);

        approvalDecisionRepository.save(ApprovalDecision.builder()
                .requestType("SHIFT_SWAP")
                .requestId(saved.getId())
                .approverId(actor.getId())
                .decision(ApprovalStatus.CANCELLED.value())
                .reason(cleanReason)
                .build());

        auditLogService.record(
                "CANCEL_SHIFT_CHANGE_REQUEST",
                "ShiftChangeRequest",
                saved.getId(),
                actor,
                ApprovalStatus.PENDING.value(),
                ApprovalStatus.CANCELLED.value() + (cleanReason != null ? "; lý do: " + cleanReason : ""));

        return ShiftChangeRequestDTO.fromEntity(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceCorrectionResponseDTO cancelAttendanceCorrection(Long correctionId, User actor, String reason) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        EmployeeRequest correction = employeeRequestRepository
                .findByIdAndRequestType(correctionId, EmployeeRequestType.ATTENDANCE_CORRECTION)
                .orElseThrow(() -> new AppException(ErrorCode.CORRECTION_NOT_FOUND, "Không tìm thấy yêu cầu giải trình chấm công!"));

        if (correction.getUser() == null || !correction.getUser().getId().equals(actor.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ người gửi mới được thu hồi đơn giải trình này");
        }

        Long attId = correction.getAttendance() != null ? correction.getAttendance().getId() : null;
        Attendance attendance = attId != null
                ? attendanceRepository.findByIdForUpdate(attId).orElse(null)
                : null;
        LocalDate targetDate = attendance != null && attendance.getDate() != null
                ? attendance.getDate().toLocalDate()
                : correction.getStartDate().toLocalDate();

        lateRequestIntakeService.assertSourceAction(
                "ATTENDANCE_CORRECTION", correction.getId(), actor.getId(), targetDate, targetDate);

        entityManager.refresh(correction);
        entityManager.lock(correction, LockModeType.PESSIMISTIC_WRITE);
        if (correction.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED, "Chỉ có thể thu hồi đơn giải trình đang chờ duyệt");
        }

        String cleanReason = trimReason(reason);
        EmployeeRequestPayload.AttendanceCorrectionPayload payload =
                EmployeeRequestPayload.parseCorrection(correction.getPayloadJson());
        correction.setStatus(ApprovalStatus.CANCELLED);
        if (cleanReason != null) {
            correction.setPayloadJson(EmployeeRequestPayload.toJson(payload.withDecision(actor, "Người gửi thu hồi: " + cleanReason)));
        }
        EmployeeRequest saved = employeeRequestRepository.save(correction);
        employeeRequestRepository.flush();

        lateRequestIntakeService.closeRejectedSource(
                PayrollAdjustmentCaseRequest.SourceKind.ATTENDANCE_CORRECTION, saved.getId(), actor);

        approvalDecisionRepository.save(ApprovalDecision.builder()
                .requestType("ATTENDANCE_CORRECTION")
                .requestId(saved.getId())
                .approverId(actor.getId())
                .decision(ApprovalStatus.CANCELLED.value())
                .reason(cleanReason)
                .build());

        auditLogService.record(
                "CANCEL_ATTENDANCE_CORRECTION",
                "AttendanceCorrection",
                saved.getId(),
                actor,
                ApprovalStatus.PENDING.value(),
                ApprovalStatus.CANCELLED.value() + (cleanReason != null ? "; lý do: " + cleanReason : ""));

        return AttendanceCorrectionResponseDTO.fromEntity(saved);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelRemoteCheckIn(Long attendanceId, User actor, String reason) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        Attendance attendance = attendanceRepository.findByIdForUpdate(attendanceId)
                .orElseThrow(() -> new AppException(ErrorCode.REMOTE_REQUEST_NOT_FOUND, "Không tìm thấy yêu cầu điểm danh từ xa!"));

        if (attendance.getUser() == null || !attendance.getUser().getId().equals(actor.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ người gửi mới được thu hồi yêu cầu điểm danh từ xa này");
        }
        if (attendance.getStatus() != AttendanceStatus.PENDING_REMOTE
                && attendance.getStatus() != AttendanceStatus.PENDING_REMOTE_CHECKOUT) {
            throw new AppException(ErrorCode.INVALID_ATTENDANCE_STATE, "Chỉ có thể thu hồi yêu cầu điểm danh từ xa đang chờ duyệt");
        }

        LocalDate targetDate = attendance.getDate().toLocalDate();
        requestGate.assertOpenForRequest(targetDate, targetDate, attendance.getUser().getDepartmentId());

        String cleanReason = trimReason(reason);
        AttendanceStatus oldStatus = attendance.getStatus();
        String oldSnapshot = "status=" + oldStatus + "; date=" + attendance.getDate() + "; note=" + attendance.getNote();

        if (oldStatus == AttendanceStatus.PENDING_REMOTE_CHECKOUT) {
            // Bảo toàn checkInTime sáng tại VP, chỉ hủy phần check-out từ xa
            attendance.setCheckOutTime(null);
            attendance.setWorkedMinutes(null);
            attendance.setOvertimeMinutes(0);
            if (targetDate.isBefore(LocalDate.now())) {
                attendance.setStatus(AttendanceStatus.FORGOT_CHECKOUT);
            } else if (attendanceService != null && attendance.getShift() != null && attendance.getCheckInTime() != null) {
                attendance.setStatus(attendanceService.evaluateScheduledShiftCheckInStatus(
                        attendance.getShift(),
                        new java.sql.Timestamp(attendance.getCheckInTime().getTime()).toLocalDateTime()));
            } else {
                attendance.setStatus(AttendanceStatus.ON_TIME);
            }
            attendance.setNote("Nhân viên thu hồi yêu cầu Check-out từ xa" + (cleanReason != null ? ": " + cleanReason : ""));
            attendanceRepository.save(attendance);
            auditLogService.record(
                    "CANCEL_REMOTE_CHECKOUT",
                    "Attendance",
                    attendanceId,
                    actor,
                    oldSnapshot,
                    "status=" + attendance.getStatus() + (cleanReason != null ? "; lý do: " + cleanReason : ""));
            return;
        }

        boolean hasLinkedRequests = employeeRequestRepository.existsByAttendanceId(attendanceId);
        boolean hasLogs = attendanceLogRepository.existsByAttendanceId(attendanceId);

        auditLogService.record(
                "CANCEL_REMOTE_CHECKIN",
                "Attendance",
                attendanceId,
                actor,
                oldSnapshot,
                "CANCELLED" + (cleanReason != null ? "; lý do: " + cleanReason : ""));

        if (!hasLinkedRequests && !hasLogs) {
            attendanceRepository.delete(attendance);
        } else {
            attendance.setStatus(AttendanceStatus.REJECTED);
            attendance.setCheckInTime(null);
            attendance.setCheckOutTime(null);
            attendance.setWorkedMinutes(null);
            attendance.setNote("Nhân viên thu hồi yêu cầu từ xa" + (cleanReason != null ? ": " + cleanReason : ""));
            attendanceRepository.save(attendance);
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LeaveRequestDTO cancelPendingLeaveOrOvertime(Long leaveId, User actor, String reason) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        EmployeeRequest leave = employeeRequestRepository.findByIdAndRequestTypeIn(leaveId, LEAVE_AND_OT)
                .orElseThrow(() -> new AppException(ErrorCode.LEAVE_REQUEST_NOT_FOUND));

        Long employeeId = leave.getUser() != null ? leave.getUser().getId() : null;
        if (!Objects.equals(actor.getId(), employeeId)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Chỉ người gửi mới được thu hồi đơn này");
        }

        lateRequestIntakeService.assertSourceAction(
                "LEAVE", leave.getId(), employeeId,
                leave.getStartDate().toLocalDate(), leave.getEndDate().toLocalDate());

        userRepository.findByIdForLeaveUpdate(employeeId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        entityManager.refresh(leave);
        if (leave.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED, "Chỉ có thể thu hồi đơn đang chờ duyệt");
        }

        String cleanReason = trimReason(reason);
        leave.setStatus(ApprovalStatus.CANCELLED);
        EmployeeRequest saved = employeeRequestRepository.save(leave);
        employeeRequestRepository.flush();

        lateRequestIntakeService.closeRejectedSource(
                PayrollAdjustmentCaseRequest.SourceKind.LEAVE, saved.getId(), actor);

        approvalDecisionRepository.save(ApprovalDecision.builder()
                .requestType("LEAVE")
                .requestId(saved.getId())
                .approverId(actor.getId())
                .decision(ApprovalStatus.CANCELLED.value())
                .reason(cleanReason)
                .build());

        auditLogService.record(
                "CANCEL_OWN_LEAVE",
                "LeaveRequest",
                saved.getId(),
                actor,
                ApprovalStatus.PENDING.value(),
                ApprovalStatus.CANCELLED.value() + (cleanReason != null ? "; lý do: " + cleanReason : ""));

        return LeaveRequestDTO.fromEntity(saved);
    }

    private static String trimReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.trim();
        if (trimmed.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lý do thu hồi tối đa 500 ký tự");
        }
        return trimmed;
    }
}
