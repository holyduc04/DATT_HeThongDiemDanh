package com.attendance.module.attendance.controller;

import com.attendance.module.schedule.model.Shift;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.RequestRejectionReason;
import com.attendance.module.attendance.dto.AttendanceCorrectionResponseDTO;
import com.attendance.module.attendance.dto.SubmitAttendanceCorrectionRequest;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceCorrection;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.auth.model.User;
import com.attendance.enums.ApprovalStatus;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@RestController
@RequestMapping("/api/v1/corrections")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class CorrectionController {

    private final AttendanceCorrectionRepository correctionRepository;
    private final AttendanceRepository attendanceRepository;
    private final AuditLogRepository auditLogRepository;
    private final ApprovalDecisionRepository approvalDecisionRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final com.attendance.module.attendance.service.AttendanceService attendanceService;
    private final com.attendance.module.auth.service.DataScopeService dataScopeService;
    private final com.attendance.module.attendance.service.TimesheetRequestGateService requestGate;
    private final LateRequestIntakeService lateRequestIntakeService;
    private final jakarta.persistence.EntityManager entityManager;

    @PostMapping("/submit")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<AttendanceCorrection> submitCorrection(@RequestBody SubmitAttendanceCorrectionRequest payload) {
        User user = authenticatedUserService.getCurrentUser();
        if (payload == null || payload.attendanceId() == null) {
            throw new AppException(ErrorCode.MISSING_REQUIRED_FIELD, "Cần chọn bản chấm công cần giải trình");
        }
        Long attendanceId = payload.attendanceId();
        String reqCheckInStr = payload.requestedCheckIn();
        String reqCheckOutStr = payload.requestedCheckOut();
        String reason = payload.reason();
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nêu lý do giải trình chấm công, tối đa 500 ký tự");
        }

        // Khóa bản công để hai request đồng thời không cùng vượt qua kiểm tra PENDING.
        Attendance attendance = attendanceRepository.findByIdForUpdate(attendanceId)
                .orElseThrow(() -> new AppException(ErrorCode.ATT_RECORD_NOT_FOUND, "Không tìm thấy bản ghi chấm công cần sửa"));

        if (attendance.getUser() == null || !attendance.getUser().getId().equals(user.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền gửi yêu cầu sửa công cho bản ghi này!");
        }
        if (correctionRepository.existsByAttendanceIdAndStatus(attendanceId, ApprovalStatus.PENDING)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Bản chấm công đã có một giải trình đang chờ xử lý");
        }

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        Timestamp reqInTs = null;
        Timestamp reqOutTs = null;
        LocalDateTime reqIn = null;
        LocalDateTime reqOut = null;

        if (reqCheckInStr != null && !reqCheckInStr.isEmpty()) {
            reqIn = LocalDateTime.parse(reqCheckInStr, formatter);
            reqInTs = Timestamp.valueOf(reqIn);
        } else if (attendance.getCheckInTime() != null) {
            reqInTs = attendance.getCheckInTime();
        }

        if (reqCheckOutStr != null && !reqCheckOutStr.isEmpty()) {
            reqOut = LocalDateTime.parse(reqCheckOutStr, formatter);
            reqOutTs = Timestamp.valueOf(reqOut);
        } else if (attendance.getCheckOutTime() != null) {
            reqOutTs = attendance.getCheckOutTime();
        }

        if (reqInTs != null && reqOutTs != null && reqOutTs.before(reqInTs)) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Giờ ra phải diễn ra sau giờ vào!");
        }
        if (java.util.Objects.equals(reqInTs, attendance.getCheckInTime())
                && java.util.Objects.equals(reqOutTs, attendance.getCheckOutTime())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Giải trình phải thay đổi ít nhất giờ vào hoặc giờ ra");
        }

        AttendanceCorrection correction = AttendanceCorrection.builder()
                .user(user)
                .attendance(attendance)
                .targetDate(attendance.getDate())
                .requestedCheckInTime(reqInTs)
                .requestedCheckOutTime(reqOutTs)
                .reason(reason.trim())
                .status(ApprovalStatus.PENDING)
                .createdAt(new Timestamp(System.currentTimeMillis()))
                .build();

        if (reqIn != null && !reqIn.toLocalDate().equals(attendance.getDate().toLocalDate())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Ngày Check-in yêu cầu sửa phải trùng với ngày của bản ghi gốc!");
        }

        if (reqOut != null && !reqOut.toLocalDate().equals(attendance.getDate().toLocalDate())) {
            // Cho phép qua ngày nếu ca làm việc qua đêm
            if (attendance.getShift() != null
                    && attendance.getShift().getEndTime().isBefore(attendance.getShift().getStartTime())) {
                if (!reqOut.toLocalDate().equals(attendance.getDate().toLocalDate().plusDays(1))) {
                    throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Ngày Check-out yêu cầu sửa không hợp lệ cho ca qua đêm!");
                }
            } else {
                throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Ngày Check-out yêu cầu sửa phải trùng với ngày của bản ghi gốc!");
            }
        }

        LateRequestIntakeService.Intake lateIntake = null;
        if (payload.lateIntakeId() == null) {
            requestGate.assertOpenForRequest(attendance.getDate().toLocalDate(), attendance.getDate().toLocalDate(), user.getDepartmentId());
        } else {
            lateIntake = lateRequestIntakeService.assertSubmit(payload.lateIntakeId(), user.getId(),
                    "ATTENDANCE_CORRECTION", "CORRECTION", attendance.getDate().toLocalDate(),
                    attendance.getDate().toLocalDate(), attendanceId, null, null, null, reason);
        }
        AttendanceCorrection saved = correctionRepository.save(correction);
        if (lateIntake != null) {
            correctionRepository.flush();
            lateRequestIntakeService.consume(lateIntake, saved.getId(), user);
        }
        return ApiResponse.success("Gửi yêu cầu chỉnh sửa công thành công! Vui lòng chờ duyệt.", saved);
    }

    @PostMapping("/{correctionId}/approve")
    @PreAuthorize("hasAuthority('correction:approve')")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<Void> approveCorrection(@PathVariable Long correctionId) {
        User approver = authenticatedUserService.getCurrentUser();
        AttendanceCorrection correction = correctionRepository.findById(correctionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy yêu cầu chỉnh sửa công!"));

        Attendance attendance = correction.getAttendance();
        if (attendance == null || attendance.getUser() == null) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Bản ghi chấm công không hợp lệ!");
        }
        lateRequestIntakeService.assertSourceAction("ATTENDANCE_CORRECTION", correctionId,
                attendance.getUser().getId(), attendance.getDate().toLocalDate(), attendance.getDate().toLocalDate());
        entityManager.refresh(correction);
        entityManager.refresh(attendance);
        if (correction.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQ_ALREADY_PROCESSED, "Yêu cầu này đã được xử lý trước đó!");
        }

        if (approver != null && attendance.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Người nộp đơn không được tự phê duyệt yêu cầu sửa công của chính mình!");
        }

        if (!dataScopeService.canAccessUser(attendance.getUser().getId(), "correction:approve")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền duyệt yêu cầu ngoài phòng ban của mình!");
        }

        String oldValues = String.format("CheckIn: %s, CheckOut: %s, WorkedMinutes: %s",
                attendance.getCheckInTime(), attendance.getCheckOutTime(), attendance.getWorkedMinutes());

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
            com.attendance.module.schedule.model.Shift effectiveShift = attendance.getShift();
            int totalMinutes = attendanceService.calculateActualWorkingMinutes(in, out, effectiveShift, attendance.getUser(), attendance.getDate());
            attendance.setWorkedMinutes(totalMinutes);
            attendance.setOvertimeMinutes(attendanceService.calculateApprovedOvertimeMinutes(
                    effectiveShift, attendance.getUser(), attendance.getDate(), in, out));
        }

        attendance.setNote(
                "Đã được chỉnh sửa công bởi " + (approver != null ? approver.getFullName() : "Quản trị viên") + ". Lý do: " + correction.getReason());
        attendanceRepository.save(attendance);

        correction.setStatus(ApprovalStatus.APPROVED);
        correction.setApprover(approver);
        correctionRepository.save(correction);

        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .requestType("ATTENDANCE_CORRECTION")
                    .requestId(correction.getId())
                    .approverId(approver.getId())
                    .decision(ApprovalStatus.APPROVED.value())
                    .reason(correction.getReason())
                    .build());
        }

        String newValues = String.format("CheckIn: %s, CheckOut: %s, WorkedMinutes: %s",
                attendance.getCheckInTime(), attendance.getCheckOutTime(), attendance.getWorkedMinutes());

        AuditLog log = AuditLog.builder()
                .action("APPROVE_TIME_CORRECTION")
                .entityName("Attendance")
                .entityId(attendance.getId())
                .performedByUserId(approver != null ? approver.getId() : null)
                .performedByLabel(approver != null && approver.getEmail() != null && !approver.getEmail().isBlank()
                        ? approver.getEmail()
                        : "SYSTEM")
                .oldValues(AuditLog.normalizeJsonValue(oldValues))
                .newValues(AuditLog.normalizeJsonValue(newValues))
                .build();
        auditLogRepository.save(log);

        return ApiResponse.success("Duyệt sửa công thành công. Dữ liệu đã được lưu vết!", null);
    }

    @PostMapping("/{correctionId}/reject")
    @PreAuthorize("hasAuthority('correction:approve')")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<Void> rejectCorrection(@PathVariable Long correctionId,
            @Valid @RequestBody RequestRejectionReason body) {
        User approver = authenticatedUserService.getCurrentUser();
        AttendanceCorrection correction = correctionRepository.findById(correctionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy yêu cầu chỉnh sửa công!"));

        Attendance attendance = correction.getAttendance();
        if (attendance == null || attendance.getUser() == null) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Bản ghi chấm công không hợp lệ!");
        }
        lateRequestIntakeService.assertSourceAction("ATTENDANCE_CORRECTION", correctionId,
                attendance.getUser().getId(), attendance.getDate().toLocalDate(), attendance.getDate().toLocalDate());
        entityManager.refresh(correction);
        if (correction.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQ_ALREADY_PROCESSED, "Yêu cầu này đã được xử lý trước đó!");
        }

        if (approver != null && attendance.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Không được tự từ chối yêu cầu sửa công của chính mình!");
        }

        if (!dataScopeService.canAccessUser(attendance.getUser().getId(), "correction:approve")) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền từ chối yêu cầu ngoài phòng ban của mình!");
        }

        String rejectionReason = body.trimmedReason();

        correction.setStatus(ApprovalStatus.REJECTED);
        correction.setApprover(approver);
        correction.setRejectionReason(rejectionReason);
        correctionRepository.save(correction);
        correctionRepository.flush();
        lateRequestIntakeService.closeRejectedSource(
                com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest.SourceKind.ATTENDANCE_CORRECTION,
                correctionId, approver);

        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .requestType("ATTENDANCE_CORRECTION")
                    .requestId(correction.getId())
                    .approverId(approver.getId())
                    .decision(ApprovalStatus.REJECTED.value())
                    .reason(rejectionReason)
                    .build());
        }

        return ApiResponse.success("Đã từ chối yêu cầu sửa công!", null);
    }

    @GetMapping("/my-requests")
    public ApiResponse<List<AttendanceCorrection>> getMyCorrections() {
        User user = authenticatedUserService.getCurrentUser();
        return ApiResponse.success(correctionRepository.findByUserIdOrderByCreatedAtDesc(user.getId()));
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAuthority('correction:approve')")
    @Transactional(readOnly = true)
    public ApiResponse<List<AttendanceCorrectionResponseDTO>> getPendingCorrections() {
        return ApiResponse.success(correctionRepository
                .findByStatusAndUserIdInOrderByCreatedAtDesc(ApprovalStatus.PENDING, dataScopeService.visibleUserIds("correction:approve"))
                .stream()
                .map(AttendanceCorrectionResponseDTO::fromEntity)
                .toList());
    }

}
