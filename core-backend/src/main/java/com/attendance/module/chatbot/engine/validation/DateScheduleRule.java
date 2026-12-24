package com.attendance.module.chatbot.engine.validation;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.chatbot.engine.common.PayloadParser;
import com.attendance.module.leave.service.workday.ResolvedWorkday;
import com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Kiểm tra tính hợp lệ của ngày/khoảng ngày (endDate >= startDate, quá khứ/tương lai, ngày làm việc).
 */
@Component
@Order(20)
public class DateScheduleRule implements ActionValidationRule {

    private static final Set<String> SUPPORTED_OPS = Set.of(
            "create_leave_request",
            "create_overtime_request",
            "create_shift_change_request",
            "create_attendance_correction"
    );

    @Autowired(required = false)
    private WorkdayResolutionCoordinator workdayResolutionCoordinator;

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    @Override
    public boolean supports(String operationId) {
        return operationId != null && SUPPORTED_OPS.contains(operationId);
    }

    @Override
    public ValidationResult validate(ActionValidationContext ctx) {
        return switch (ctx.operationId()) {
            case "create_leave_request" -> validateLeaveDates(ctx);
            case "create_shift_change_request" -> validateFutureOrToday(ctx, "targetDate", "đổi ca");
            case "create_overtime_request" -> validateFutureOrToday(ctx, "startDate", "đăng ký làm thêm giờ (OT)");
            case "create_attendance_correction" -> validateCorrectionDate(ctx);
            default -> ValidationResult.ok();
        };
    }

    private ValidationResult validateLeaveDates(ActionValidationContext ctx) {
        LocalDate start = PayloadParser.getDate(ctx.payload(), "startDate");
        LocalDate end = PayloadParser.getDate(ctx.payload(), "endDate");
        if (start == null) return ValidationResult.ok();
        if (end != null && end.isBefore(start)) {
            return ValidationResult.reject("Ngày kết thúc (" + end + ") không được nhỏ hơn ngày bắt đầu (" + start + ").");
        }
        LocalDate effectiveEnd = end != null ? end : start;
        if (workdayResolutionCoordinator == null) return ValidationResult.ok();

        List<ResolvedWorkday> days = workdayResolutionCoordinator.resolveRange(ctx.currentUser(), start, effectiveEnd);
        if (days == null || days.isEmpty()) return ValidationResult.ok();

        boolean hasWorkingDay = days.stream().anyMatch(d -> d != null && d.isWorkingDay() && !d.isDayOff());
        if (hasWorkingDay) return ValidationResult.ok();

        if (days.size() == 1) {
            ResolvedWorkday single = days.get(0);
            String label = single.displayLabel() != null && !single.displayLabel().isBlank()
                    ? single.displayLabel() : "ngày nghỉ";
            String title = single.ruleTitle() != null && !single.ruleTitle().isBlank()
                    ? " (" + single.ruleTitle() + ")" : "";
            return ValidationResult.reject("Ngày " + single.date() + " là " + label + title
                    + ", không phải ngày làm việc nên không cần tạo đơn xin nghỉ phép.");
        }
        return ValidationResult.reject("Khoảng thời gian từ " + start + " đến " + effectiveEnd
                + " không có ngày làm việc theo lịch hiện tại nên không cần tạo đơn xin nghỉ phép.");
    }

    private ValidationResult validateFutureOrToday(ActionValidationContext ctx, String key, String label) {
        LocalDate target = PayloadParser.getDate(ctx.payload(), key);
        if (target != null && target.isBefore(ctx.today())) {
            return ValidationResult.reject("Không thể " + label + " cho ngày trong quá khứ (" + target + ").");
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateCorrectionDate(ActionValidationContext ctx) {
        if (attendanceRepository == null) return ValidationResult.ok();
        Long attendanceId = PayloadParser.getLong(ctx.payload(), "attendanceId");
        if (attendanceId == null) return ValidationResult.ok();
        Attendance att = attendanceRepository.findById(attendanceId).orElse(null);
        if (att != null && att.getDate() != null && att.getDate().toLocalDate().isAfter(ctx.today())) {
            return ValidationResult.reject("Không thể giải trình chấm công cho ngày trong tương lai ("
                    + att.getDate().toLocalDate() + ").");
        }
        return ValidationResult.ok();
    }
}
