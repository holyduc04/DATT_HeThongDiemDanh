package com.attendance.module.chatbot.engine.validation;

import com.attendance.enums.LeavePayPolicy;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.chatbot.engine.common.PayloadParser;
import com.attendance.module.chatbot.engine.common.PeriodInfo;
import com.attendance.module.chatbot.engine.common.PeriodLookup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Set;

/**
 * Kiểm tra trạng thái kỳ DB (kỳ phép năm chưa khởi tạo, kỳ công/kỳ lương đã khóa) qua {@link PeriodLookup}.
 */
@Component
@Order(30)
public class PeriodLockRule implements ActionValidationRule {

    private static final Set<String> SUPPORTED_OPS = Set.of(
            "create_leave_request",
            "create_overtime_request",
            "create_shift_change_request",
            "create_attendance_correction",
            "create_salary_advance"
    );

    @Autowired(required = false)
    private PeriodLookup periodLookup;

    @Autowired(required = false)
    private AttendanceRepository attendanceRepository;

    @Override
    public boolean supports(String operationId) {
        return operationId != null && SUPPORTED_OPS.contains(operationId);
    }

    @Override
    public ValidationResult validate(ActionValidationContext ctx) {
        if (periodLookup == null) return ValidationResult.ok();
        return switch (ctx.operationId()) {
            case "create_leave_request" -> validateLeavePeriod(ctx);
            case "create_salary_advance" -> validatePayrollPeriod(ctx);
            default -> validateTimesheetPeriod(ctx);
        };
    }

    private ValidationResult validateLeavePeriod(ActionValidationContext ctx) {
        String payPolicy = PayloadParser.getString(ctx.payload(), "payPolicy");
        String type = PayloadParser.getString(ctx.payload(), "type");
        if (LeavePayPolicy.NGHI_KHONG_LUONG.value().equalsIgnoreCase(payPolicy)
                || LeavePayPolicy.NGHI_KHONG_LUONG.value().equalsIgnoreCase(type)) {
            return ValidationResult.ok();
        }
        LocalDate start = PayloadParser.getDate(ctx.payload(), "startDate");
        if (start == null) return ValidationResult.ok();
        LocalDate end = PayloadParser.getDate(ctx.payload(), "endDate");
        LocalDate effectiveEnd = (end != null && !end.isBefore(start)) ? end : start;

        for (int year = start.getYear(); year <= effectiveEnd.getYear(); year++) {
            PeriodInfo info = periodLookup.leavePeriod(ctx.currentUser().getId(), year);
            if (info.blocked()) {
                return ValidationResult.reject(info.message());
            }
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateTimesheetPeriod(ActionValidationContext ctx) {
        LocalDate target = resolveTimesheetDate(ctx);
        if (target == null) return ValidationResult.ok();
        PeriodInfo info = periodLookup.timesheetPeriod(target.getMonthValue(), target.getYear());
        return info.blocked() ? ValidationResult.reject(info.message()) : ValidationResult.ok();
    }

    private ValidationResult validatePayrollPeriod(ActionValidationContext ctx) {
        int month = PayloadParser.getInt(ctx.payload(), "month", ctx.today().getMonthValue());
        int year = PayloadParser.getInt(ctx.payload(), "year", ctx.today().getYear());
        PeriodInfo info = periodLookup.payrollPeriod(month, year);
        return info.blocked() ? ValidationResult.reject(info.message()) : ValidationResult.ok();
    }

    private LocalDate resolveTimesheetDate(ActionValidationContext ctx) {
        if ("create_attendance_correction".equals(ctx.operationId()) && attendanceRepository != null) {
            Long attendanceId = PayloadParser.getLong(ctx.payload(), "attendanceId");
            if (attendanceId != null) {
                Attendance att = attendanceRepository.findById(attendanceId).orElse(null);
                if (att != null && att.getDate() != null) return att.getDate().toLocalDate();
            }
        }
        LocalDate d = PayloadParser.getDate(ctx.payload(), "targetDate");
        return d != null ? d : PayloadParser.getDate(ctx.payload(), "startDate");
    }
}
