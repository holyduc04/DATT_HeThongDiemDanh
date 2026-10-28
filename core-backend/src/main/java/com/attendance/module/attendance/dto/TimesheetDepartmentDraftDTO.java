package com.attendance.module.attendance.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Provisional source summary; the locked daily snapshot remains payroll's source. */
public record TimesheetDepartmentDraftDTO(
        Long periodId,
        Integer revisionNumber,
        Long departmentId,
        LocalDate asOfDate,
        boolean finalSnapshot,
        long scheduledShifts,
        long recordedShifts,
        long approvedLeaveShifts,
        long absentShifts,
        long unresolvedShifts,
        long unmatchedAttendances,
        BigDecimal scheduledHours,
        BigDecimal recordedHours,
        BigDecimal overtimeHours) { }
