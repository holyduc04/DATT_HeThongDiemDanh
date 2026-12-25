package com.attendance.module.attendance.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Provisional source summary; the locked daily snapshot remains payroll's source. */
public record TimesheetDepartmentDraftDTO(
        Long periodId,
        Integer revisionNumber,
        Long departmentId,
        LocalDate startDate,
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
            List<String> notes,
            List<ShiftDetail> shifts) {
        public DailyLine {
            notes = notes == null ? List.of() : List.copyOf(notes);
            shifts = shifts == null ? List.of() : List.copyOf(shifts);
        }
    }

    public record ShiftDetail(
            Long shiftId,
            String shiftName,
            String shiftType,
            String status,
            String checkInTime,
            String checkOutTime,
            BigDecimal scheduledHours,
            BigDecimal recordedHours,
            BigDecimal overtimeHours,
            String note,
            Long attendanceId,
            String resolutionAction) {
        public ShiftDetail(
                Long shiftId,
                String shiftName,
                String shiftType,
                String status,
                String checkInTime,
                String checkOutTime,
                BigDecimal scheduledHours,
                BigDecimal recordedHours,
                BigDecimal overtimeHours,
                String note) {
            this(shiftId, shiftName, shiftType, status, checkInTime, checkOutTime,
                    scheduledHours, recordedHours, overtimeHours, note, null, null);
        }
    }
}
