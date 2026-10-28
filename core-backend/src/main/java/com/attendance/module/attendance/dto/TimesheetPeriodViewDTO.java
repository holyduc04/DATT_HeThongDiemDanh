package com.attendance.module.attendance.dto;

import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.attendance.model.TimesheetPeriod;

/** Period coordinates and state only; scoped readers do not receive operator metadata. */
public record TimesheetPeriodViewDTO(Long id, Integer month, Integer year,
                                     TimesheetPeriodStatus status, Integer currentRevision) {
    public static TimesheetPeriodViewDTO fromEntity(TimesheetPeriod period) {
        return period == null ? null : new TimesheetPeriodViewDTO(period.getId(), period.getMonth(),
                period.getYear(), period.getStatus(), period.getCurrentRevision());
    }
}
