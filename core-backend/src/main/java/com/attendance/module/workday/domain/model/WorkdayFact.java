package com.attendance.module.workday.domain.model;

import com.attendance.enums.AttendanceStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Dữ liệu đầu vào bất biến của một ca phân công trong ngày cho lõi đánh giá Hexagon.
 */
public record WorkdayFact(
        Long userId,
        LocalDate workDate,
        Long shiftId,
        String shiftName,
        Long attendanceId,
        AttendanceStatus attendanceStatus,
        LocalDateTime checkInTime,
        LocalDateTime checkOutTime,
        Integer workedMinutes,
        Integer overtimeMinutes,
        boolean approvedLeaveForDate,
        boolean workingDay,
        boolean countsInNominalWorkdays,
        LocalDate today
) {
}
