package com.attendance.module.chatbot.context;

import java.util.Collections;
import java.util.List;

/**
 * Ngữ cảnh tóm tắt đơn giải trình công và bổ sung công theo Domain ADJUSTMENT.
 */
public record AdjustmentSummaryContext(
        int pendingCount,
        int approvedCount,
        int rejectedCount,
        List<String> recentRequests
) {
    public static AdjustmentSummaryContext empty() {
        return new AdjustmentSummaryContext(0, 0, 0, Collections.emptyList());
    }
}
