package com.attendance.module.attendance.dto;

import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.attendance.model.TimesheetPeriod;

import java.time.LocalDate;

/** Period coordinates and state only; scoped readers do not receive operator metadata. */
public record TimesheetPeriodViewDTO(Long id, Integer month, Integer year,
                                     LocalDate startDate, LocalDate endDate,
                                     TimesheetPeriodStatus status, Integer currentRevision) {
    public static TimesheetPeriodViewDTO fromEntity(TimesheetPeriod period) {
        return period == null ? null : new TimesheetPeriodViewDTO(period.getId(), period.getMonth(),
                period.getYear(), period.getStartDate(), period.getEndDate(),
                period.getStatus(), period.getCurrentRevision());
    }

    public static TimesheetPeriodViewDTO fromEntity(TimesheetPeriod period, LocalDate resolvedStartDate, LocalDate resolvedEndDate) {
        return period == null ? null : new TimesheetPeriodViewDTO(period.getId(), period.getMonth(),
                period.getYear(),
                period.getStartDate() != null ? period.getStartDate() : resolvedStartDate,
                period.getEndDate() != null ? period.getEndDate() : resolvedEndDate,
                period.getStatus(), period.getCurrentRevision());
    }
}
