package com.attendance.module.workday.application;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.workday.domain.model.PeriodWindow;
import com.attendance.module.workday.domain.policy.PeriodRangeResolver;
import com.attendance.module.workday.port.out.ClockPort;
import com.attendance.module.workday.port.out.TimesheetPeriodPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * Application Service bọc {@link PeriodRangeResolver} cùng các Outbound Port,
 * là điểm truy cập duy nhất cho khoảng ngày kỳ chốt công xuyên suốt Draft, Confirm, Lock, Snapshot và Payroll.
 */
@Service
@RequiredArgsConstructor
public class PeriodWindowService {

    private final TimesheetPeriodPort timesheetPeriodPort;
    private final ClockPort clockPort;
    private final PeriodRangeResolver rangeResolver = new PeriodRangeResolver();

    public LocalDate resolveInitialStartDate(int month, int year) {
        LocalDate prevEnd = timesheetPeriodPort.findPreviousLockedPeriodEndDate(month, year).orElse(null);
        return rangeResolver.resolveStartDate(month, year, prevEnd);
    }

    public PeriodWindow resolveDraftWindow(TimesheetPeriod period, LocalDate requestedCutoffDate) {
        if (period == null) {
            return new PeriodWindow(null, null, true);
        }
        LocalDate prevEnd = period.getStartDate() == null
                ? timesheetPeriodPort.findPreviousLockedPeriodEndDate(period.getMonth(), period.getYear()).orElse(null)
                : null;
        return rangeResolver.resolveDraftWindow(
                period.getMonth(),
                period.getYear(),
                period.getStartDate(),
                period.getEndDate(),
                prevEnd,
                requestedCutoffDate,
                clockPort.today()
        );
    }

    public PeriodWindow resolveLockWindow(TimesheetPeriod period, LocalDate requestedCutoffDate) {
        if (period == null) {
            throw new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công");
        }
        LocalDate prevEnd = period.getStartDate() == null
                ? timesheetPeriodPort.findPreviousLockedPeriodEndDate(period.getMonth(), period.getYear()).orElse(null)
                : null;
        try {
            return rangeResolver.resolveLockWindow(
                    period.getMonth(),
                    period.getYear(),
                    period.getStartDate(),
                    prevEnd,
                    requestedCutoffDate,
                    clockPort.today()
            );
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, ex.getMessage());
        }
    }
}
