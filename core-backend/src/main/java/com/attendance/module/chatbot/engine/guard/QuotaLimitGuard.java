package com.attendance.module.chatbot.engine.guard;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionType;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Guard kiểm tra hạn ngạch số dư ngày phép hoặc trần thời gian làm việc.
 */
@Component
public class QuotaLimitGuard implements ActionGuard {

    @Override
    public String getName() {
        return "QuotaLimitGuard";
    }

    @Override
    public int getOrder() {
        return 20;
    }

    @Override
    public boolean supports(ActionType actionType) {
        return actionType == ActionType.CREATE_LEAVE_REQUEST;
    }

    @Override
    public GuardResult evaluate(ActionType actionType, User user, Map<String, Object> payload) {
        if (payload == null) {
            return GuardResult.passed();
        }

        String leaveTypeName = (String) payload.get("leaveTypeName");
        if (leaveTypeName != null && leaveTypeName.toLowerCase().contains("phép năm")) {
            Object deductibleObj = payload.get("actualDeductibleDays");
            Object totalDaysObj = payload.get("totalDays");
            Object availableObj = payload.get("availableLeaveDays");

            int deductibleDays = deductibleObj instanceof Number n ? n.intValue()
                    : (totalDaysObj instanceof Number t ? t.intValue() : 0);
            long availableDays = availableObj instanceof Number a ? a.longValue() : 12;

            if (deductibleDays > availableDays) {
                return GuardResult.warning("INSUFFICIENT_ANNUAL_LEAVE",
                        String.format("Số ngày trừ phép thực tế (%d ngày) vượt quá số dư phép năm khả dụng (%d ngày). Bạn cần xác nhận chấp thuận nghỉ không hưởng lương cho phần vượt quá.",
                                deductibleDays, availableDays));
            }
        }

        return GuardResult.passed();
    }
}
