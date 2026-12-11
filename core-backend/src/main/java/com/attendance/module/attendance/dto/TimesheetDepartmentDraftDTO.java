package com.attendance.module.attendance.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
        BigDecimal overtimeHours,
        List<DailyLine> dailyLines) {

    public record DailyLine(
            Long userId,
            String employeeName,
            LocalDate workDate,
            long scheduledShifts,
            long recordedShifts,
            long approvedLeaveShifts,
            long absentShifts,
            long unresolvedShifts,
            long unmatchedAttendances,
            BigDecimal scheduledHours,
            BigDecimal recordedHours,
            BigDecimal overtimeHours,
            List<String> notes) { }
}
