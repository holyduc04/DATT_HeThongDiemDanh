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
                || actionType == ActionType.BOOK_APPOINTMENT_REQUEST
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

        // 2. Kiểm tra lịch hẹn làm việc
        if (actionType == ActionType.BOOK_APPOINTMENT_REQUEST) {
            String apptDateStr = (String) payload.get("appointmentDate");
            String startTimeStr = (String) payload.get("startTime");

            if (apptDateStr != null) {
                try {
                    LocalDate apptDate = LocalDate.parse(apptDateStr);
                    if (apptDate.isBefore(today)) {
                        return GuardResult.fatal("PAST_APPOINTMENT",
                                "Không thể đặt lịch hẹn cho một ngày trong quá khứ (" + apptDate + ").");
                    }
                    if (apptDate.isEqual(today) && startTimeStr != null) {
                        try {
                            LocalTime startTime = LocalTime.parse(startTimeStr);
                            if (startTime.isBefore(LocalTime.now().plusMinutes(15))) {
                                return GuardResult.fatal("TOO_SOON_APPOINTMENT",
                                        "Lịch hẹn trong ngày cần được đặt trước tối thiểu 15 phút.");
                            }
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        // 3. Kiểm tra đổi ca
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
