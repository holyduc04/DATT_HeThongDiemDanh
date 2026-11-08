package com.attendance.module.chatbot.context;

import com.attendance.enums.ApprovalStatus;
import com.attendance.module.leave.model.LeaveRequest;
import java.time.LocalDate;
import java.util.List;

public record LeaveSummaryContext(
        int availableDays,
        int reservedDays,
        List<LeaveRequest> recentRequests
) {
    public static LeaveSummaryContext empty() {
        return new LeaveSummaryContext(0, 0, java.util.Collections.emptyList());
    }

    public boolean isOnLeaveToday() {
        return isOnLeaveOn(LocalDate.now());
    }

    public boolean isOnLeaveOn(LocalDate date) {
        if (recentRequests == null || recentRequests.isEmpty() || date == null) {
            return false;
        }
        for (LeaveRequest req : recentRequests) {
            if (req.getStatus() == ApprovalStatus.APPROVED
                    && req.getStartDate() != null && req.getEndDate() != null) {
                LocalDate start = req.getStartDate().toLocalDate();
                LocalDate end = req.getEndDate().toLocalDate();
                if (!date.isBefore(start) && !date.isAfter(end)) {
                    return true;
                }
            }
        }
        return false;
    }
}
