package com.attendance.module.chatbot.engine.validation;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.chatbot.engine.common.PayloadParser;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Chặn thu hồi/hủy đơn (cancel_*) khi đơn không tồn tại, không thuộc người đang chat hoặc không còn PENDING.
 */
@Component
@Order(50)
public class CancelRequestRule implements ActionValidationRule {

    private static final Set<String> SUPPORTED_OPS = Set.of(
            "cancel_leave_or_overtime_request",
            "cancel_shift_change_request",
            "cancel_attendance_correction",
            "cancel_salary_advance"
    );

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private SalaryAdvanceRepository salaryAdvanceRepository;

    @Override
    public boolean supports(String operationId) {
        return operationId != null && SUPPORTED_OPS.contains(operationId);
    }

    @Override
    public ValidationResult validate(ActionValidationContext ctx) {
        Long requestId = PayloadParser.getLong(ctx.pathParams(), "id");
        if (requestId == null) {
            requestId = PayloadParser.getLong(ctx.payload(), "id");
        }
        if (requestId == null || ctx.currentUser() == null || ctx.currentUser().getId() == null) {
            return ValidationResult.ok();
        }
        Long userId = ctx.currentUser().getId();
        if ("cancel_salary_advance".equals(ctx.operationId())) {
            return validateSalaryAdvanceCancel(requestId, userId);
        }
        return validateEmployeeRequestCancel(ctx.operationId(), requestId, userId);
    }

    private ValidationResult validateEmployeeRequestCancel(String opId, Long requestId, Long userId) {
        if (employeeRequestRepository == null) return ValidationResult.ok();
        List<EmployeeRequestType> types = switch (opId) {
            case "cancel_leave_or_overtime_request" -> List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME);
            case "cancel_shift_change_request" -> List.of(EmployeeRequestType.SHIFT_CHANGE);
            case "cancel_attendance_correction" -> List.of(EmployeeRequestType.ATTENDANCE_CORRECTION);
            default -> List.of();
        };
        EmployeeRequest req = employeeRequestRepository.findByIdAndRequestTypeIn(requestId, types).orElse(null);
        if (req == null) {
            return ValidationResult.reject("Không tìm thấy đơn phù hợp với mã yêu cầu cần thu hồi.");
        }
        if (req.getUser() == null || !Objects.equals(req.getUser().getId(), userId)) {
            return ValidationResult.reject("Bạn chỉ có thể thu hồi đơn do chính mình tạo.");
        }
        if (req.getStatus() != ApprovalStatus.PENDING) {
            return ValidationResult.reject("Đơn này đã được xử lý, chỉ có thể thu hồi đơn đang chờ duyệt.");
        }
        return ValidationResult.ok();
    }

    private ValidationResult validateSalaryAdvanceCancel(Long requestId, Long userId) {
        if (salaryAdvanceRepository == null) return ValidationResult.ok();
        SalaryAdvance adv = salaryAdvanceRepository.findById(requestId).orElse(null);
        if (adv == null) {
            return ValidationResult.reject("Không tìm thấy đơn tạm ứng lương cần thu hồi.");
        }
        if (adv.getUser() == null || !Objects.equals(adv.getUser().getId(), userId)) {
            return ValidationResult.reject("Bạn chỉ có thể thu hồi đơn tạm ứng lương của chính mình.");
        }
        if (adv.getStatus() != ApprovalStatus.PENDING) {
            return ValidationResult.reject("Đơn tạm ứng này đã được xử lý, chỉ có thể thu hồi đơn đang chờ duyệt.");
        }
        return ValidationResult.ok();
    }
}
