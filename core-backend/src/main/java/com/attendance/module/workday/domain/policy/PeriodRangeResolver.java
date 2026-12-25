package com.attendance.module.workday.domain.policy;

import com.attendance.module.workday.domain.model.PeriodWindow;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Pure Domain Policy: xác định khoảng ngày hiệu lực của kỳ chấm công theo mô hình nối tiếp (Chained Cutoff).
 * - Ngày bắt đầu kỳ tháng M = (ngày chốt kỳ tháng trước + 1) nếu kỳ trước đã chốt; ngược lại = ngày 01 tháng M.
 * - Ngày kết thúc kỳ khi đang OPEN = min(today, cuối tháng M) nếu chưa chỉ định cutoffDate.
 * - Ngày kết thúc kỳ khi khóa = cutoffDate do HR chọn (mặc định min(today, cuối tháng M)), miễn startDate <= cutoffDate <= today.
 */
public class PeriodRangeResolver {

    public LocalDate resolveStartDate(int month, int year, LocalDate previousLockedEndDate) {
        if (previousLockedEndDate != null) {
            return previousLockedEndDate.plusDays(1);
        }
        return LocalDate.of(year, month, 1);
    }

    public PeriodWindow resolveDraftWindow(
            int month,
            int year,
            LocalDate storedStartDate,
            LocalDate storedEndDate,
            LocalDate previousLockedEndDate,
            LocalDate requestedCutoffDate,
            LocalDate today
    ) {
        LocalDate start = storedStartDate != null
                ? storedStartDate
                : resolveStartDate(month, year, previousLockedEndDate);
        if (storedEndDate != null) {
            return new PeriodWindow(start, storedEndDate, false);
        }
        LocalDate monthEnd = YearMonth.of(year, month).atEndOfMonth();
        LocalDate effectiveToday = today != null ? today : LocalDate.now();
        LocalDate defaultEnd = resolveDefaultCutoff(start, monthEnd, effectiveToday);
        LocalDate end = requestedCutoffDate != null ? requestedCutoffDate : defaultEnd;
        if (end == null) {
            return new PeriodWindow(start, null, true);
        }
        if (end.isAfter(effectiveToday)) {
            end = effectiveToday;
        }
        if (end.isBefore(start)) {
            return new PeriodWindow(start, null, true);
        }
        return new PeriodWindow(start, end, true);
    }

    public PeriodWindow resolveLockWindow(
            int month,
            int year,
            LocalDate storedStartDate,
            LocalDate previousLockedEndDate,
            LocalDate requestedCutoffDate,
            LocalDate today
    ) {
        LocalDate start = storedStartDate != null
                ? storedStartDate
                : resolveStartDate(month, year, previousLockedEndDate);
        LocalDate effectiveToday = today != null ? today : LocalDate.now();
        LocalDate monthEnd = YearMonth.of(year, month).atEndOfMonth();
        LocalDate defaultCutoff = resolveDefaultCutoff(start, monthEnd, effectiveToday);
        LocalDate cutoff = requestedCutoffDate != null
                ? requestedCutoffDate
                : (defaultCutoff != null ? defaultCutoff : effectiveToday);

        if (cutoff.isAfter(effectiveToday)) {
            throw new IllegalArgumentException("Không thể chốt công cho ngày tương lai (" + cutoff + ")");
        }
        if (cutoff.isBefore(start)) {
            throw new IllegalArgumentException(
                    "Ngày chốt công (" + cutoff + ") không được trước ngày bắt đầu kỳ (" + start + ")");
        }
        return new PeriodWindow(start, cutoff, false);
    }

    /**
     * Ngày chốt mặc định:
     * - Kỳ quá khứ (today > cuối tháng): lấy cuối tháng.
     * - Kỳ tháng hiện tại (đang mở): mặc định đến hôm qua (today - 1, không nhỏ hơn startDate)
     *   để tránh kéo các ca đang làm dở của hôm nay vào nhóm "Chưa xử lý".
     */
    private LocalDate resolveDefaultCutoff(LocalDate start, LocalDate monthEnd, LocalDate today) {
        if (today.isBefore(start)) {
            return null;
        }
        if (today.isAfter(monthEnd)) {
            return monthEnd;
        }
        LocalDate yesterday = today.minusDays(1);
        if (yesterday.isBefore(start)) {
            return start;
        }
        return yesterday.isBefore(monthEnd) ? yesterday : monthEnd;
    }
}
