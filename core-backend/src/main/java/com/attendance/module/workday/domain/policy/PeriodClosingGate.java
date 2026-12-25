package com.attendance.module.workday.domain.policy;

import com.attendance.module.workday.domain.model.ClosingBlocker;
import com.attendance.module.workday.domain.model.ClosingGateResult;

import java.util.List;

/**
 * Pure Domain Gate: 1 cổng kiểm tra duy nhất cho cả Xác nhận phòng ban và Khóa bảng công toàn công ty.
 */
public class PeriodClosingGate {

    public ClosingGateResult evaluate(
            List<ClosingBlocker> shiftBlockers,
            long pendingLeaves,
            long pendingShiftChanges,
            long pendingCorrections,
            long pendingRemote,
            long pendingLateIntakes
    ) {
        List<ClosingBlocker> blockers = shiftBlockers == null ? List.of() : List.copyOf(shiftBlockers);
        long totalPending = pendingLeaves + pendingShiftChanges + pendingCorrections + pendingRemote + pendingLateIntakes;
        boolean allowed = totalPending == 0 && blockers.isEmpty();
        return new ClosingGateResult(
                allowed,
                blockers,
                pendingLeaves,
                pendingShiftChanges,
                pendingCorrections,
                pendingRemote,
                pendingLateIntakes
        );
    }
}
