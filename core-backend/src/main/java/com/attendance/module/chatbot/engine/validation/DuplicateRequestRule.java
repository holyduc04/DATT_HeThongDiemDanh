package com.attendance.module.chatbot.engine.validation;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.chatbot.engine.common.PayloadParser;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Chặn tạo đơn trùng khoảng ngày hoặc trùng bản ghi chấm công đang PENDING/APPROVED.
 */
@Component
@Order(40)
public class DuplicateRequestRule implements ActionValidationRule {

    private static final Set<String> SUPPORTED_OPS = Set.of(
            "create_leave_request",
            "create_overtime_request",
            "create_shift_change_request",
            "create_attendance_correction"
    );

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Override
    public boolean supports(String operationId) {
        return operationId != null && SUPPORTED_OPS.contains(operationId);
    }

    @Override
    public ValidationResult validate(ActionValidationContext ctx) {
        if (employeeRequestRepository == null || ctx.currentUser() == null || ctx.currentUser().getId() == null) {
            return ValidationResult.ok();
        }
        Long userId = ctx.currentUser().getId();
        return switch (ctx.operationId()) {
            case "create_leave_request" -> checkDateOverlap(userId, EmployeeRequestType.LEAVE, "xin nghỉ phép",
                    PayloadParser.getDate(ctx.payload(), "startDate"),
                    PayloadParser.getDate(ctx.payload(), "endDate"));
            case "create_overtime_request" -> checkDateOverlap(userId, EmployeeRequestType.OVERTIME, "đăng ký OT",
                    PayloadParser.getDate(ctx.payload(), "startDate"),
                    PayloadParser.getDate(ctx.payload(), "startDate"));
            case "create_shift_change_request" -> checkDateOverlap(userId, EmployeeRequestType.SHIFT_CHANGE, "đổi ca",
                    PayloadParser.getDate(ctx.payload(), "targetDate"),
                    PayloadParser.getDate(ctx.payload(), "targetDate"));
            case "create_attendance_correction" -> checkDuplicateCorrection(ctx);
            default -> ValidationResult.ok();
        };
    }

    private ValidationResult checkDateOverlap(
            Long userId, EmployeeRequestType type, String label, LocalDate start, LocalDate end) {
        if (start == null) return ValidationResult.ok();
        LocalDate effectiveEnd = (end != null && !end.isBefore(start)) ? end : start;
        long count = employeeRequestRepository.countOverlappingRequests(
                userId, List.of(type), Date.valueOf(start), Date.valueOf(effectiveEnd));
        if (count > 0) {
            String rangeText = start.equals(effectiveEnd) ? "ngày " + start : "khoảng " + start + " đến " + effectiveEnd;
            return ValidationResult.reject("Bạn đã có đơn " + label + " đang chờ duyệt hoặc đã được duyệt trùng "
                    + rangeText + ". Vui lòng kiểm tra hoặc thu hồi đơn cũ trước khi tạo đơn mới.");
        }
        return ValidationResult.ok();
    }

    private ValidationResult checkDuplicateCorrection(ActionValidationContext ctx) {
        Long attendanceId = PayloadParser.getLong(ctx.payload(), "attendanceId");
        if (attendanceId == null) return ValidationResult.ok();
        boolean exists = employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                EmployeeRequestType.ATTENDANCE_CORRECTION, attendanceId, ApprovalStatus.PENDING);
        if (exists) {
            return ValidationResult.reject(
                    "Bản ghi chấm công này đã có một đơn giải trình đang chờ duyệt, không thể gửi trùng.");
        }
        return ValidationResult.ok();
    }
}
