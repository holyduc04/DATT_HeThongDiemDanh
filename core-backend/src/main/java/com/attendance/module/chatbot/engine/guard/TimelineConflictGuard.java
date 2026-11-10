package com.attendance.module.chatbot.engine.guard;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Map;

/**
 * Guard chống trùng lặp dòng thời gian (đè đơn nghỉ phép/OT, xung đột lịch).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TimelineConflictGuard implements ActionGuard {

    @Autowired(required = false)
    private final LeaveRequestRepository leaveRequestRepository;

    @Override
    public String getName() {
        return "TimelineConflictGuard";
    }

    @Override
    public int getOrder() {
        return 15;
    }

    @Override
    public boolean supports(ActionType actionType) {
        return actionType == ActionType.CREATE_LEAVE_REQUEST;
    }

    @Override
    public GuardResult evaluate(ActionType actionType, User user, Map<String, Object> payload) {
        if (payload == null || user == null || user.getId() == null || leaveRequestRepository == null) {
            return GuardResult.passed();
        }

        if (actionType == ActionType.CREATE_LEAVE_REQUEST) {
            String startDateStr = (String) payload.get("startDate");
            String endDateStr = (String) payload.get("endDate");

            if (startDateStr != null && endDateStr != null) {
                try {
                    LocalDate start = LocalDate.parse(startDateStr);
                    LocalDate end = LocalDate.parse(endDateStr);

                    long overlaps = leaveRequestRepository.countOverlappingRequests(
                            user.getId(), Date.valueOf(start), Date.valueOf(end));

                    if (overlaps > 0) {
                        return GuardResult.fatal("OVERLAPPING_LEAVE_REQUEST",
                                String.format("Bạn đã có %d đơn xin nghỉ phép hoặc làm thêm giờ (ở trạng thái Chờ duyệt / Đã duyệt) trùng khoảng thời gian từ %s đến %s.",
                                        overlaps, start, end));
                    }
                } catch (Exception e) {
                    log.warn("Lỗi kiểm tra xung đột thời gian nghỉ: {}", e.getMessage());
                }
            }
        }

        return GuardResult.passed();
    }
}
