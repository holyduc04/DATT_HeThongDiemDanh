package com.attendance.module.attendance.dto;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import java.sql.Date;
import java.sql.Timestamp;

/** Work attendance summary; never serializes user, department or branch entities. */
public record RemoteAttendanceResponseDTO(Long id, UserSummary user, ShiftSummary shift,
        Date date, Timestamp checkInTime, Timestamp checkOutTime,
        AttendanceStatus status, String note) {
    public record UserSummary(Long id, String fullName) {}
    public record ShiftSummary(Long id, String shiftName) {}
    public static RemoteAttendanceResponseDTO fromEntity(Attendance a) {
        return new RemoteAttendanceResponseDTO(a.getId(),
                a.getUser() == null ? null : new UserSummary(a.getUser().getId(), a.getUser().getFullName()),
                a.getShift() == null ? null : new ShiftSummary(a.getShift().getId(), a.getShift().getShiftName()),
                a.getDate(), a.getCheckInTime(), a.getCheckOutTime(),
                a.getStatus(), a.getNote());
    }
}
