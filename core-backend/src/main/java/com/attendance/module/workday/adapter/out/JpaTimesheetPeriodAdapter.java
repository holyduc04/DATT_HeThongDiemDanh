package com.attendance.module.workday.adapter.out;

import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.workday.port.out.TimesheetPeriodPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class JpaTimesheetPeriodAdapter implements TimesheetPeriodPort {

    private final TimesheetPeriodRepository periodRepository;

    @Override
    public Optional<LocalDate> findPreviousLockedPeriodEndDate(int month, int year) {
        YearMonth previous = YearMonth.of(year, month).minusMonths(1);
        return periodRepository.findByMonthAndYear(previous.getMonthValue(), previous.getYear())
                .filter(p -> p.getStatus() == TimesheetPeriodStatus.LOCKED
                        || p.getStatus() == TimesheetPeriodStatus.ARCHIVED)
                .map(p -> p.getEndDate() != null ? p.getEndDate() : previous.atEndOfMonth());
    }
}
