package com.attendance.module.chatbot.engine.validation;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.enums.UserRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.common.PayloadParser;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Kiểm tra trạng thái tài khoản, hồ sơ làm việc và tư cách thực tập sinh trước khi tạo đơn mới.
 */
@Component
@Order(10)
public class EmployeeStatusRule implements ActionValidationRule {

    @Autowired(required = false)
    private EmploymentProfileRepository employmentProfileRepository;

    @Override
    public boolean supports(String operationId) {
        return operationId != null && operationId.startsWith("create_");
    }

    @Override
    public ValidationResult validate(ActionValidationContext ctx) {
        User user = ctx.currentUser();
        if (user == null || user.getId() == null) {
            return ValidationResult.reject("Không xác định được thông tin nhân sự hiện tại.");
        }
        if (user.getStatus() != null && user.getStatus() != AccountStatus.ACTIVE) {
            return ValidationResult.reject("Tài khoản của bạn hiện không ở trạng thái hoạt động, không thể tạo đơn mới.");
        }
        EmploymentProfile profile = employmentProfileRepository != null
                ? employmentProfileRepository.findByUserId(user.getId()).orElse(null)
                : null;
        if (profile != null && profile.getEmploymentStatus() == EmploymentStatus.TERMINATED) {
            return ValidationResult.reject("Hồ sơ nhân sự của bạn đã nghỉ việc, không thể tạo đơn mới.");
        }
        if (profile != null && profile.getEmploymentStatus() == EmploymentStatus.SUSPENDED) {
            return ValidationResult.reject("Hồ sơ nhân sự của bạn đang tạm đình chỉ công tác, không thể tạo đơn mới.");
        }
        boolean isIntern = UserRole.fromValue(user.getRole()) == UserRole.INTERN
                || (profile != null && profile.getEmploymentStatus() == EmploymentStatus.INTERN);
        if (isIntern && "create_leave_request".equals(ctx.operationId()) && !isExplicitUnpaid(ctx)) {
            return ValidationResult.reject(
                    "Nhân sự thực tập không có quỹ phép năm; nếu cần xin nghỉ, vui lòng chọn nghỉ không hưởng lương.");
        }
        return ValidationResult.ok();
    }

    private boolean isExplicitUnpaid(ActionValidationContext ctx) {
        String payPolicy = PayloadParser.getString(ctx.payload(), "payPolicy");
        String type = PayloadParser.getString(ctx.payload(), "type");
        return LeavePayPolicy.NGHI_KHONG_LUONG.value().equalsIgnoreCase(payPolicy)
                || LeavePayPolicy.NGHI_KHONG_LUONG.value().equalsIgnoreCase(type);
    }
}
