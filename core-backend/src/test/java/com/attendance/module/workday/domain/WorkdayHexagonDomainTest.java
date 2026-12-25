package com.attendance.module.workday.domain;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.workday.domain.model.ClosingBlocker;
import com.attendance.module.workday.domain.model.ClosingGateResult;
import com.attendance.module.workday.domain.model.PeriodWindow;
import com.attendance.module.workday.domain.model.ReconciliationDecision;
import com.attendance.module.workday.domain.model.WorkdayFact;
import com.attendance.module.workday.domain.model.WorkdayOutcome;
import com.attendance.module.workday.domain.model.WorkdayResolutionAction;
import com.attendance.module.workday.domain.policy.DayReconciliationPolicy;
import com.attendance.module.workday.domain.policy.PeriodClosingGate;
import com.attendance.module.workday.domain.policy.PeriodRangeResolver;
import com.attendance.module.workday.domain.policy.WorkdayEvaluationEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pure Java Hexagon unit tests: chạy trực tiếp không cần Spring Context hay DB,
 * kiểm chứng toàn bộ luật nghiệp vụ lõi (PeriodRangeResolver, WorkdayEvaluationEngine,
 * DayReconciliationPolicy, PeriodClosingGate).
 */
class WorkdayHexagonDomainTest {

    private final PeriodRangeResolver rangeResolver = new PeriodRangeResolver();
    private final WorkdayEvaluationEngine evaluationEngine = new WorkdayEvaluationEngine();
    private final DayReconciliationPolicy reconciliationPolicy = new DayReconciliationPolicy();
    private final PeriodClosingGate closingGate = new PeriodClosingGate();

    @Test
    @DisplayName("1. PeriodRangeResolver: chuỗi kỳ chốt công nối tiếp trước & sau Tết không trùng hoặc bỏ sót ngày")
    void periodRangeResolver_chainsTetEarlyCutoffContinuously() {
        // Tháng 12/2026 (kỳ đầu): chốt sớm ngày 25/12/2026
        PeriodWindow dec = rangeResolver.resolveLockWindow(
                12, 2026, null, null, LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 25));
        assertThat(dec.startDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(dec.endDate()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(dec.provisional()).isFalse();

        // Tháng 01/2027 (chốt sớm trước nghỉ Tết ngày 20/01): bắt đầu từ 26/12/2026 -> 20/01/2027
        PeriodWindow jan = rangeResolver.resolveLockWindow(
                1, 2027, null, dec.endDate(), LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 20));
        assertThat(jan.startDate()).isEqualTo(LocalDate.of(2026, 12, 26));
        assertThat(jan.endDate()).isEqualTo(LocalDate.of(2027, 1, 20));

        // Tháng 02/2027 (sau Tết): bắt đầu từ 21/01/2027 -> 28/02/2027
        PeriodWindow feb = rangeResolver.resolveLockWindow(
                2, 2027, null, jan.endDate(), LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 1));
        assertThat(feb.startDate()).isEqualTo(LocalDate.of(2027, 1, 21));
        assertThat(feb.endDate()).isEqualTo(LocalDate.of(2027, 2, 28));

        // Khi kỳ hiện tại đang OPEN (hôm nay 25/12/2026) và không truyền cutoffDate -> mặc định đối soát đến hôm qua 24/12
        PeriodWindow defaultOpenDec = rangeResolver.resolveDraftWindow(
                12, 2026, null, null, null, null, LocalDate.of(2026, 12, 25));
        assertThat(defaultOpenDec.startDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(defaultOpenDec.endDate()).isEqualTo(LocalDate.of(2026, 12, 24));
    }

    @Test
    @DisplayName("2. PeriodRangeResolver: từ chối chốt ngày tương lai hoặc ngày trước startDate")
    void periodRangeResolver_rejectsFutureOrBeforeStartCutoff() {
        assertThatThrownBy(() -> rangeResolver.resolveLockWindow(
                12, 2026, LocalDate.of(2026, 12, 1), null,
                LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 25)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("tương lai");

        assertThatThrownBy(() -> rangeResolver.resolveLockWindow(
                1, 2027, LocalDate.of(2026, 12, 26), null,
                LocalDate.of(2026, 12, 25), LocalDate.of(2027, 1, 20)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("trước ngày bắt đầu kỳ");
    }

    @Test
    @DisplayName("3. WorkdayEvaluationEngine: đánh giá đủ 4 kết quả chuẩn + gợi ý thao tác xử lý trực tiếp")
    void evaluationEngine_mapsAllCoreCasesWithoutInventingNewStatuses() {
        LocalDate today = LocalDate.of(2026, 12, 25);
        LocalDate pastDay = LocalDate.of(2026, 12, 17);

        // Đủ vào + ra -> RECORDED, không chặn
        WorkdayOutcome worked = evaluationEngine.evaluate(new WorkdayFact(
                1L, pastDay, 5L, "Ca hành chính", 10L, AttendanceStatus.LATE,
                pastDay.atTime(9, 0), pastDay.atTime(17, 0), 420, 0,
                false, true, true, today));
        assertThat(worked.shiftStatus()).isEqualTo("RECORDED");
        assertThat(worked.blocking()).isFalse();
        assertThat(worked.resolutionAction()).isNull();

        // Đã check-in nhưng FORGOT_CHECKOUT -> UNRESOLVED + gợi ý MANUAL_CHECKOUT
        WorkdayOutcome forgot = evaluationEngine.evaluate(new WorkdayFact(
                1L, pastDay, 5L, "Ca hành chính", 11L, AttendanceStatus.FORGOT_CHECKOUT,
                pastDay.atTime(9, 12), null, null, 0,
                false, true, true, today));
        assertThat(forgot.shiftStatus()).isEqualTo("UNRESOLVED");
        assertThat(forgot.blocking()).isTrue();
        assertThat(forgot.resolutionAction()).isEqualTo(WorkdayResolutionAction.MANUAL_CHECKOUT);

        // Chờ duyệt remote / check-out từ xa -> UNRESOLVED + gợi ý APPROVE_REMOTE
        WorkdayOutcome remotePending = evaluationEngine.evaluate(new WorkdayFact(
                1L, pastDay, 5L, "Ca hành chính", 12L, AttendanceStatus.PENDING_REMOTE_CHECKOUT,
                pastDay.atTime(8, 0), pastDay.atTime(17, 0), null, 0,
                false, true, true, today));
        assertThat(remotePending.shiftStatus()).isEqualTo("UNRESOLVED");
        assertThat(remotePending.resolutionAction()).isEqualTo(WorkdayResolutionAction.APPROVE_REMOTE);

        // Ngày quá khứ chưa có bản ghi chấm công -> UNRESOLVED + gợi ý MARK_ABSENT
        WorkdayOutcome missingPast = evaluationEngine.evaluate(new WorkdayFact(
                1L, pastDay, 5L, "Ca hành chính", null, null,
                null, null, null, 0,
                false, true, true, today));
        assertThat(missingPast.shiftStatus()).isEqualTo("UNRESOLVED");
        assertThat(missingPast.resolutionAction()).isEqualTo(WorkdayResolutionAction.MARK_ABSENT);

        // Ngày hôm nay chưa chấm công -> UNRESOLVED nhưng KHÔNG gợi ý chốt vắng
        WorkdayOutcome missingToday = evaluationEngine.evaluate(new WorkdayFact(
                1L, today, 5L, "Ca hành chính", null, null,
                null, null, null, 0,
                false, true, true, today));
        assertThat(missingToday.shiftStatus()).isEqualTo("UNRESOLVED");
        assertThat(missingToday.resolutionAction()).isNull();

        // Ngày hôm nay đã check-in đang trong ca -> Đang trong ca làm việc, KHÔNG hiện nút chốt giờ ra
        WorkdayOutcome inShiftToday = evaluationEngine.evaluate(new WorkdayFact(
                1L, today, 5L, "Ca hành chính", 14L, AttendanceStatus.LATE,
                today.atTime(9, 19), null, null, 0,
                false, true, true, today));
        assertThat(inShiftToday.shiftStatus()).isEqualTo("UNRESOLVED");
        assertThat(inShiftToday.note()).isEqualTo("Đang trong ca làm việc");
        assertThat(inShiftToday.resolutionAction()).isNull();

        // Có đơn nghỉ duyệt + không chấm công -> APPROVED_LEAVE; có cả 2 -> CONFLICT
        WorkdayOutcome leaveOk = evaluationEngine.evaluate(new WorkdayFact(
                1L, pastDay, 5L, "Ca hành chính", null, null,
                null, null, null, 0,
                true, true, true, today));
        assertThat(leaveOk.shiftStatus()).isEqualTo("APPROVED_LEAVE");
        assertThat(leaveOk.blocking()).isFalse();

        WorkdayOutcome conflict = evaluationEngine.evaluate(new WorkdayFact(
                1L, pastDay, 5L, "Ca hành chính", 13L, AttendanceStatus.ON_TIME,
                pastDay.atTime(8, 0), pastDay.atTime(17, 0), 480, 0,
                true, true, true, today));
        assertThat(conflict.shiftStatus()).isEqualTo("CONFLICT");
        assertThat(conflict.blocking()).isTrue();
    }

    @Test
    @DisplayName("4. DayReconciliationPolicy: chuyển REJECTED qua ngày thành ABSENT & tôn trọng ngưỡng ca đêm +2h")
    void reconciliationPolicy_convertsRejectedToAbsentAndRespectsOvernightGrace() {
        LocalDate today = LocalDate.of(2026, 12, 25);
        assertThat(reconciliationPolicy.decideAbsence(null, today.minusDays(1), today))
                .isEqualTo(ReconciliationDecision.MARK_ABSENT);
        assertThat(reconciliationPolicy.decideAbsence(AttendanceStatus.REJECTED, today.minusDays(1), today))
                .isEqualTo(ReconciliationDecision.CONVERT_REJECTED_TO_ABSENT);
        assertThat(reconciliationPolicy.decideAbsence(AttendanceStatus.ON_TIME, today.minusDays(1), today))
                .isEqualTo(ReconciliationDecision.NONE);

        // Ca đêm kết thúc 06:00 -> lúc 07:30 chưa đóng, lúc 08:05 đóng FORGOT_CHECKOUT
        assertThat(reconciliationPolicy.shouldCloseForgotCheckout(
                AttendanceStatus.ON_TIME, today.minusDays(1), true, LocalTime.of(6, 0),
                LocalDateTime.of(today, LocalTime.of(7, 30)), false)).isFalse();
        assertThat(reconciliationPolicy.shouldCloseForgotCheckout(
                AttendanceStatus.ON_TIME, today.minusDays(1), true, LocalTime.of(6, 0),
                LocalDateTime.of(today, LocalTime.of(8, 5)), false)).isTrue();
    }

    @Test
    @DisplayName("5. PeriodClosingGate: dùng chung 1 cổng kiểm tra cho cả Xác nhận phòng và Khóa bảng công")
    void closingGate_blocksOnPendingRequestsOrUnresolvedShifts() {
        ClosingGateResult clean = closingGate.evaluate(List.of(), 0, 0, 0, 0, 0);
        assertThat(clean.allowed()).isTrue();

        ClosingGateResult blockedByShift = closingGate.evaluate(
                List.of(new ClosingBlocker(1L, "Phạm Quốc Dũng", LocalDate.of(2026, 12, 17), 5L,
                        "Thiếu giờ ra", WorkdayResolutionAction.MANUAL_CHECKOUT)),
                0, 0, 0, 0, 0);
        assertThat(blockedByShift.allowed()).isFalse();
        assertThat(blockedByShift.buildErrorMessage())
                .contains("Phạm Quốc Dũng")
                .contains("2026-12-17")
                .contains("Thiếu giờ ra");

        ClosingGateResult blockedByRequests = closingGate.evaluate(List.of(), 1, 0, 0, 0, 0);
        assertThat(blockedByRequests.allowed()).isFalse();
        assertThat(blockedByRequests.buildErrorMessage()).contains("Còn đơn chờ xử lý trong kỳ");
    }
}
