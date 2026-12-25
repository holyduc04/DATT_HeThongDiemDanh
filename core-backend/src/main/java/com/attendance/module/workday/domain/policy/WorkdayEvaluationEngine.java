package com.attendance.module.workday.domain.policy;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.workday.domain.model.WorkdayFact;
import com.attendance.module.workday.domain.model.WorkdayOutcome;
import com.attendance.module.workday.domain.model.WorkdayResolutionAction;

/**
 * Pure Domain Engine: nguồn sự thật duy nhất để đánh giá một ca phân công trong ngày.
 * Dùng chung cho Bảng công nháp (TimesheetDraftService), Cổng đóng kỳ (PeriodClosingGate)
 * và Chụp sổ công (DailyTimesheetSnapshotService).
 */
public class WorkdayEvaluationEngine {

    public WorkdayOutcome evaluate(WorkdayFact fact) {
        if (fact == null) {
            return WorkdayOutcome.unresolved(null, "Thiếu dữ liệu ca làm việc");
        }
        AttendanceStatus status = fact.attendanceStatus();
        boolean pastDay = fact.workDate() != null && fact.today() != null && fact.workDate().isBefore(fact.today());

        if (fact.approvedLeaveForDate()) {
            if (status == null || status == AttendanceStatus.APPROVED_LEAVE || status == AttendanceStatus.ABSENT) {
                return WorkdayOutcome.approvedLeave("Nghỉ phép đã duyệt");
            }
            return WorkdayOutcome.conflict("Xung đột đơn nghỉ và chấm công");
        }

        if (status == null) {
            return WorkdayOutcome.unresolved(
                    pastDay ? WorkdayResolutionAction.MARK_ABSENT : null,
                    "Chưa có dữ liệu chấm công");
        }

        if (status == AttendanceStatus.APPROVED_LEAVE) {
            return WorkdayOutcome.approvedLeave("Nghỉ phép đã duyệt");
        }

        if (status == AttendanceStatus.ABSENT) {
            return WorkdayOutcome.absent("Vắng mặt");
        }

        if (status == AttendanceStatus.PENDING_REMOTE) {
            return WorkdayOutcome.unresolved(WorkdayResolutionAction.APPROVE_REMOTE, "Chấm công từ xa chờ duyệt");
        }

        if (status == AttendanceStatus.PENDING_REMOTE_CHECKOUT) {
            return WorkdayOutcome.unresolved(WorkdayResolutionAction.APPROVE_REMOTE, "Check-out từ xa chờ duyệt");
        }

        if (status == AttendanceStatus.REJECTED) {
            return WorkdayOutcome.unresolved(
                    pastDay ? WorkdayResolutionAction.MARK_ABSENT : null,
                    "Chấm công từ xa bị từ chối");
        }

        if (status == AttendanceStatus.FORGOT_CHECKOUT) {
            return WorkdayOutcome.unresolved(
                    fact.attendanceId() != null ? WorkdayResolutionAction.MANUAL_CHECKOUT : null,
                    "Thiếu giờ ra");
        }

        if (fact.checkOutTime() == null
                || fact.workedMinutes() == null
                || fact.workedMinutes() < 0) {
            if (!pastDay) {
                return WorkdayOutcome.unresolved(null, "Đang trong ca làm việc");
            }
            return WorkdayOutcome.unresolved(
                    fact.attendanceId() != null ? WorkdayResolutionAction.MANUAL_CHECKOUT : null,
                    "Thiếu giờ ra");
        }

        return WorkdayOutcome.recorded(null);
    }
}
