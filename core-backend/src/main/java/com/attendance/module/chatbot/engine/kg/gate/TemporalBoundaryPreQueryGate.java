package com.attendance.module.chatbot.engine.kg.gate;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/**
 * Chốt 3 — Cổng Chặn Biên Thời Gian Tập Trung ({@code TemporalBoundaryPreQueryGate}):
 * <p>
 * Nguồn sự thật duy nhất phân tách miền dữ liệu đã phát sinh ({@code REALIZED_ONLY}) với miền kế hoạch/quy định
 * ({@code PLANNING_ALLOWED}):
 * <ul>
 *   <li>{@code PAYROLL}: chặn cứng kỳ lương tương lai ({@code YearMonth > currentYm}) -&gt; {@code FUTURE_PERIOD_BLOCKED}.</li>
 *   <li>{@code ATTENDANCE}, {@code OVERVIEW}: chặn cứng ngày/khoảng ngày hoàn toàn trong tương lai ({@code startDate > today})
 *       -&gt; {@code FUTURE_DATE_BLOCKED}; nếu khoảng vắt từ quá khứ/hôm nay sang tương lai ({@code startDate <= today < endDate})
 *       thì tự cắt {@code endDate = today}.</li>
 *   <li>{@code SCHEDULE}, {@code LEAVE}, {@code POLICY}, {@code ORG}, {@code PERMISSION}: cho phép tra cứu tương lai bình thường.</li>
 * </ul>
 */
@Component
public class TemporalBoundaryPreQueryGate implements PreQueryGate {

    public static final String GATE_NAME = "TEMPORAL_BOUNDARY_GATE";
    private static final DateTimeFormatter VI_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Các miền chỉ tồn tại dữ liệu đã phát sinh thực tế — CẤM truy vấn trong tương lai. */
    public static final Set<String> REALIZED_ONLY_DOMAINS = Set.of(
            "PAYROLL", "ATTENDANCE", "OVERVIEW"
    );

    /** Các miền kế hoạch/lịch/quy chế đã ban hành trước — được phép tra cứu tương lai. */
    public static final Set<String> PLANNING_ALLOWED_DOMAINS = Set.of(
            "SCHEDULE", "LEAVE", "POLICY", "ORG", "PERMISSION"
    );

    @Override
    public int order() {
        return 30;
    }

    @Override
    public String name() {
        return GATE_NAME;
    }

    @Override
    public GateDecision evaluate(PreQueryContext context) {
        if (context == null) {
            return GateDecision.allow();
        }
        String domain = context.normalizedDomain();
        if (!REALIZED_ONLY_DOMAINS.contains(domain)) {
            return GateDecision.allow();
        }
        LocalDate today = context.today() != null ? context.today() : LocalDate.now();

        if ("PAYROLL".equals(domain)) {
            YearMonth currentYm = YearMonth.from(today);
            YearMonth requestedYm = resolvePayrollYearMonth(context, currentYm);
            if (requestedYm != null && requestedYm.isAfter(currentYm)) {
                return GateDecision.reject(
                        "FUTURE_PERIOD_BLOCKED",
                        String.format(
                                "Kỳ lương tháng %02d/%d nằm trong tương lai (hôm nay là %s), chưa bắt đầu chu kỳ làm việc nên chưa có dữ liệu bảng lương hay lương thực nhận.",
                                requestedYm.getMonthValue(), requestedYm.getYear(), today.format(VI_DATE)),
                        GATE_NAME);
            }
            return GateDecision.allow();
        }

        // ATTENDANCE & OVERVIEW (theo ngày)
        LocalDate start = context.startDate();
        LocalDate end = context.endDate() != null ? context.endDate() : start;
        if (start == null && context.month() != null && context.year() != null) {
            YearMonth ym = YearMonth.of(context.year(), context.month());
            start = ym.atDay(1);
            end = ym.atEndOfMonth();
        }
        if (start != null && start.isAfter(today)) {
            String domainLabel = "OVERVIEW".equals(domain) ? "báo cáo tổng quan điều hành" : "dữ liệu chấm công thực tế";
            String rangeLabel = (end != null && !end.equals(start))
                    ? start.format(VI_DATE) + " đến " + end.format(VI_DATE)
                    : start.format(VI_DATE);
            return GateDecision.reject(
                    "FUTURE_DATE_BLOCKED",
                    String.format(
                            "Thời điểm %s nằm trong tương lai (hôm nay là %s), chưa phát sinh %s.",
                            rangeLabel, today.format(VI_DATE), domainLabel),
                    GATE_NAME);
        }
        if (start != null && end != null && end.isAfter(today)) {
            return GateDecision.allowWithDates(start, today);
        }
        return GateDecision.allow();
    }

    private static YearMonth resolvePayrollYearMonth(PreQueryContext context, YearMonth currentYm) {
        if (context.month() != null && context.month() >= 1 && context.month() <= 12) {
            int y = (context.year() != null && context.year() >= 2000 && context.year() <= 2100)
                    ? context.year() : currentYm.getYear();
            return YearMonth.of(y, context.month());
        }
        if (context.startDate() != null) {
            return YearMonth.from(context.startDate());
        }
        if (context.year() != null && context.year() > currentYm.getYear()) {
            return YearMonth.of(context.year(), 1);
        }
        return currentYm;
    }
}
