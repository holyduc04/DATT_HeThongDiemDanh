package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.Attendance;
import com.attendance.model.AttendanceCorrection;
import com.attendance.model.AuditLog;
import com.attendance.model.User;
import com.attendance.enums.ApprovalStatus;
import com.attendance.model.ApprovalDecision;
import com.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.AuditLogRepository;
import com.attendance.repository.ApprovalDecisionRepository;
import com.attendance.service.AuthenticatedUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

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
    private final com.attendance.service.AttendanceService attendanceService;
    private final com.attendance.service.DataScopeService dataScopeService;

    @PostMapping("/submit")
    public ApiResponse<AttendanceCorrection> submitCorrection(@RequestBody Map<String, String> payload) {
        User user = authenticatedUserService.getCurrentUser();
        Long attendanceId = Long.parseLong(payload.get("attendanceId"));
        String reqCheckInStr = payload.get("requestedCheckIn");
        String reqCheckOutStr = payload.get("requestedCheckOut");
        String reason = payload.get("reason");

        Attendance attendance = attendanceRepository.findById(attendanceId)
                .orElseThrow(() -> new AppException(ErrorCode.ATT_RECORD_NOT_FOUND, "Không tìm thấy bản ghi chấm công cần sửa"));

        if (attendance.getUser() == null || !attendance.getUser().getId().equals(user.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền gửi yêu cầu sửa công cho bản ghi này!");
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

        AttendanceCorrection correction = AttendanceCorrection.builder()
                .user(user)
                .attendance(attendance)
                .requestedCheckInTime(reqInTs)
                .requestedCheckOutTime(reqOutTs)
                .reason(reason)
                .status(ApprovalStatus.PENDING)
                .createdAt(new Timestamp(System.currentTimeMillis()))
                .build();

        if (reqIn != null && !reqIn.toLocalDate().equals(attendance.getDate().toLocalDate())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Ngày Check-in yêu cầu sửa phải trùng với ngày của bản ghi gốc!");
        }

        if (reqOut != null && !reqOut.toLocalDate().equals(attendance.getDate().toLocalDate())) {
            // Cho phép qua ngày nếu ca làm việc qua đêm
            if (user.getShift() != null && user.getShift().getEndTime().isBefore(user.getShift().getStartTime())) {
                if (!reqOut.toLocalDate().equals(attendance.getDate().toLocalDate().plusDays(1))) {
                    throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Ngày Check-out yêu cầu sửa không hợp lệ cho ca qua đêm!");
                }
            } else {
                throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Ngày Check-out yêu cầu sửa phải trùng với ngày của bản ghi gốc!");
            }
        }

        AttendanceCorrection saved = correctionRepository.save(correction);
        return ApiResponse.success("Gửi yêu cầu chỉnh sửa công thành công! Vui lòng chờ duyệt.", saved);
    }

    @PostMapping("/{correctionId}/approve")
    public ApiResponse<Void> approveCorrection(@PathVariable Long correctionId) {
        User approver = authenticatedUserService.getCurrentUser();
        AttendanceCorrection correction = correctionRepository.findById(correctionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy yêu cầu chỉnh sửa công!"));

        if (correction.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQ_ALREADY_PROCESSED, "Yêu cầu này đã được xử lý trước đó!");
        }

        Attendance attendance = correction.getAttendance();
        if (attendance == null || attendance.getUser() == null) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Bản ghi chấm công không hợp lệ!");
        }

        if (approver != null && attendance.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Người nộp đơn không được tự phê duyệt yêu cầu sửa công của chính mình!");
        }

        if (!dataScopeService.canAccessUser(attendance.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền duyệt yêu cầu ngoài phòng ban của mình!");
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
                "Đã được chỉnh sửa công bởi " + (approver != null ? approver.getFullName() : "Quản trị viên") + ". Lý do: " + correction.getReason());
        attendanceRepository.save(attendance);

        correction.setStatus(ApprovalStatus.APPROVED);
        correction.setApprover(approver);
        correctionRepository.save(correction);

        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .tenantId(approver.getTenantId())
                    .requestType("ATTENDANCE_CORRECTION")
                    .requestId(correction.getId())
                    .approverId(approver.getId())
                    .decision(ApprovalStatus.APPROVED.value())
                    .reason(correction.getReason())
                    .build());
        }

        String newValues = String.format("CheckIn: %s, CheckOut: %s, TotalHours: %s",
                attendance.getCheckInTime(), attendance.getCheckOutTime(), attendance.getTotalHours());

        AuditLog log = AuditLog.builder()
                .tenantId(approver != null ? approver.getTenantId() : attendance.getUser().getTenantId())
                .action("APPROVE_TIME_CORRECTION")
                .entityName("Attendance")
                .entityId(attendance.getId())
                .performedBy(approver != null ? approver.getEmail() : "system")
                .oldValues(oldValues)
                .newValues(newValues)
                .build();
        auditLogRepository.save(log);

        return ApiResponse.success("Duyệt sửa công thành công. Dữ liệu đã được lưu vết!", null);
    }

    @PostMapping("/{correctionId}/reject")
    public ApiResponse<Void> rejectCorrection(@PathVariable Long correctionId) {
        User approver = authenticatedUserService.getCurrentUser();
        AttendanceCorrection correction = correctionRepository.findById(correctionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy yêu cầu chỉnh sửa công!"));

        if (correction.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.REQ_ALREADY_PROCESSED, "Yêu cầu này đã được xử lý trước đó!");
        }

        Attendance attendance = correction.getAttendance();
        if (attendance == null || attendance.getUser() == null) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Bản ghi chấm công không hợp lệ!");
        }

        if (approver != null && attendance.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc an toàn: Không được tự từ chối yêu cầu sửa công của chính mình!");
        }

        if (!dataScopeService.canAccessUser(attendance.getUser().getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền từ chối yêu cầu ngoài phòng ban của mình!");
        }

        correction.setStatus(ApprovalStatus.REJECTED);
        correction.setApprover(approver);
        correctionRepository.save(correction);

        if (approvalDecisionRepository != null && approver != null) {
            approvalDecisionRepository.save(ApprovalDecision.builder()
                    .tenantId(approver.getTenantId())
                    .requestType("ATTENDANCE_CORRECTION")
                    .requestId(correction.getId())
                    .approverId(approver.getId())
                    .decision(ApprovalStatus.REJECTED.value())
                    .reason("Quản lý từ chối yêu cầu chỉnh sửa công")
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
    public ApiResponse<List<AttendanceCorrection>> getPendingCorrections() {
        return ApiResponse.success(correctionRepository
                .findByTenantIdAndStatusAndUserIdInOrderByCreatedAtDesc(
                        dataScopeService.currentTenantId(), ApprovalStatus.PENDING.value(), dataScopeService.visibleUserIds()));
    }
}
