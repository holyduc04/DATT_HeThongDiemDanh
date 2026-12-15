package com.attendance.module.chatbot.engine.guard;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionType;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;

/**
 * Guard kiểm tra các ràng buộc về mặt thời gian (Lead-time, quá khứ, giờ làm việc).
 */
@Component
public class TemporalWindowGuard implements ActionGuard {

    @Override
    public String getName() {
        return "TemporalWindowGuard";
    }

    @Override
    public int getOrder() {
        return 10;
    }

    @Override
    public boolean supports(ActionType actionType) {
        return actionType == ActionType.CREATE_LEAVE_REQUEST
                || actionType == ActionType.CREATE_SHIFT_CHANGE_REQUEST;
    }

    @Override
    public GuardResult evaluate(ActionType actionType, User user, Map<String, Object> payload) {
        if (payload == null) {
            return GuardResult.passed();
        }

        LocalDate today = LocalDate.now();

        // 1. Kiểm tra ngày nghỉ phép
        if (actionType == ActionType.CREATE_LEAVE_REQUEST) {
            String startDateStr = (String) payload.get("startDate");
            if (startDateStr != null) {
                try {
                    LocalDate startDate = LocalDate.parse(startDateStr);
                    if (startDate.isBefore(today)) {
                        return GuardResult.warning("PAST_DATE_LEAVE",
                                "Ngày bắt đầu nghỉ (" + startDate + ") đã trôi qua trong quá khứ. Đơn cần có giải trình cụ thể từ quản lý.");
                    }
                } catch (Exception ignored) {
                }
            }
        }

        // 2. Kiểm tra đổi ca
        if (actionType == ActionType.CREATE_SHIFT_CHANGE_REQUEST) {
            String sourceDateStr = (String) payload.get("sourceDate");
            if (sourceDateStr != null) {
                try {
                    LocalDate srcDate = LocalDate.parse(sourceDateStr);
                    if (srcDate.isBefore(today)) {
                        return GuardResult.fatal("PAST_SHIFT_CHANGE",
                                "Không thể yêu cầu đổi ca cho ca làm việc đã kết thúc trong quá khứ.");
                    }
                } catch (Exception ignored) {
                }
            }
        }

        return GuardResult.passed();
    }
}
