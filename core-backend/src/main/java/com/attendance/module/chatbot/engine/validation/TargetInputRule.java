package com.attendance.module.chatbot.engine.validation;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.chatbot.engine.common.PayloadParser;
import com.attendance.module.schedule.repository.ShiftRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Set;

/**
 * Kiểm tra dữ liệu tham chiếu tồn tại (attendanceId, shiftId) và giá trị hợp lệ (số tiền tạm ứng > 0).
 */
@Component
@Order(60)
public class TargetInputRule implements ActionValidationRule {

    private static final Set<String> SUPPORTED_OPS = Set.of(
            "create_attendance_correction",
            "create_shift_change_request",
            "create_overtime_request",
            "create_salary_advance"
    );

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Override
    public boolean supports(String operationId) {
        return operationId != null && SUPPORTED_OPS.contains(operationId);
    }

    @Override
    public ValidationResult validate(ActionValidationContext ctx) {
        return switch (ctx.operationId()) {
            case "create_attendance_correction" -> validateAttendance(ctx);
            case "create_shift_change_request" -> validateShift(ctx, "requestedShiftId", "ca làm việc muốn đổi");
            case "create_overtime_request" -> validateShift(ctx, "otShiftId", "ca làm thêm giờ (OT)");
            case "create_salary_advance" -> validateAdvanceAmount(ctx);
            default -> ValidationResult.ok();
        };
    }

    private ValidationResult validateAttendance(ActionValidationContext ctx) {
        if (attendanceRepository == null) return ValidationResult.ok();
        Long attendanceId = PayloadParser.getLong(ctx.payload(), "attendanceId");
        if (attendanceId == null) return ValidationResult.ok();
        Attendance att = attendanceRepository.findById(attendanceId).orElse(null);
        if (att == null) {
            return ValidationResult.reject("Không tìm thấy bản ghi chấm công cần giải trình trên hệ thống.");
        }
        if (att.getUser() != null && ctx.currentUser() != null
                && !Objects.equals(att.getUser().getId(), ctx.currentUser().getId())) {
            return ValidationResult.reject("Bạn chỉ có thể gửi giải trình cho bản ghi chấm công của chính mình.");
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateShift(ActionValidationContext ctx, String key, String label) {
        if (shiftRepository == null) return ValidationResult.ok();
        Long shiftId = PayloadParser.getLong(ctx.payload(), key);
        if (shiftId == null) return ValidationResult.ok();
        if (!shiftRepository.existsById(shiftId)) {
            return ValidationResult.reject("Không tìm thấy " + label + " đã chọn trong danh mục ca của hệ thống.");
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateAdvanceAmount(ActionValidationContext ctx) {
        BigDecimal amount = PayloadParser.getDecimal(ctx.payload(), "amount");
        if (amount != null && amount.compareTo(BigDecimal.ZERO) <= 0) {
            return ValidationResult.reject("Số tiền đề nghị tạm ứng phải lớn hơn 0.");
        }
        return ValidationResult.ok();
    }
}
