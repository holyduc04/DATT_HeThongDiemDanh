package com.attendance.module.workday.domain.policy;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.workday.domain.model.ReconciliationDecision;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Pure Domain Policy: tập trung toàn bộ quy tắc đối soát cuối ngày và phục hồi sau tắt máy.
 * - Không có bản ghi chấm công cho ca đã phân công -> MARK_ABSENT.
 * - Bản ghi REJECTED (từ chối remote trong ngày) không chấm lại qua hết ngày -> CONVERT_REJECTED_TO_ABSENT (hết deadlock).
 * - Bản ghi mở quá hạn chưa Check-out -> MARK_FORGOT_CHECKOUT (tôn trọng ca đêm + 2h grace).
 */
public class DayReconciliationPolicy {

    public ReconciliationDecision decideAbsence(
            AttendanceStatus existingStatus,
            LocalDate targetDate,
            LocalDate today
    ) {
        if (existingStatus == null) {
            return ReconciliationDecision.MARK_ABSENT;
        }
        if (existingStatus == AttendanceStatus.REJECTED
                && targetDate != null && today != null
                && !targetDate.isAfter(today)) {
            return ReconciliationDecision.CONVERT_REJECTED_TO_ABSENT;
        }
        return ReconciliationDecision.NONE;
    }

    public boolean shouldCloseForgotCheckout(
            AttendanceStatus status,
            LocalDate activeDate,
            boolean overnightShift,
            LocalTime shiftEndTime,
            LocalDateTime now,
            boolean includeTodayDayShifts
    ) {
        if (status == null || status == AttendanceStatus.APPROVED_LEAVE || activeDate == null || now == null) {
            return false;
        }
        LocalDate todayLocal = now.toLocalDate();
        if (activeDate.isAfter(todayLocal)) {
            return false;
        }
        if (activeDate.equals(todayLocal)) {
            return includeTodayDayShifts && !overnightShift;
        }
        if (activeDate.equals(todayLocal.minusDays(1)) && overnightShift && shiftEndTime != null) {
            LocalDateTime overnightCutoff = LocalDateTime.of(todayLocal, shiftEndTime).plusHours(2);
            return !now.isBefore(overnightCutoff);
        }
        return true;
    }
}
