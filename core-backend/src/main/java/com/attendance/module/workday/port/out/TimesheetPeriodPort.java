package com.attendance.module.workday.port.out;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Outbound Port: truy vấn thông tin kỳ công liền trước để nối chuỗi ngày chốt liên tục.
 */
public interface TimesheetPeriodPort {

    Optional<LocalDate> findPreviousLockedPeriodEndDate(int month, int year);
}
