package com.attendance.module.chatbot.context;

import com.attendance.module.leave.model.LeaveRequest;
import java.util.List;

public record LeaveSummaryContext(
        int availableDays,
        int reservedDays,
        List<LeaveRequest> recentRequests
) {
    public static LeaveSummaryContext empty() {
        return new LeaveSummaryContext(0, 0, java.util.Collections.emptyList());
    }
}
