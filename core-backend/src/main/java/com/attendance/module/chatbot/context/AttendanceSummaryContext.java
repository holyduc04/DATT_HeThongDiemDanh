package com.attendance.module.chatbot.context;

import com.attendance.module.attendance.model.Attendance;
import java.util.Optional;

public record AttendanceSummaryContext(
        Optional<Attendance> todayAttendance,
        String todayStatus,
        String todayCheckIn,
        String todayCheckOut,
        int monthWorkingDays,
        int monthLateCount
) {
    public static AttendanceSummaryContext empty() {
        return new AttendanceSummaryContext(Optional.empty(), "Chưa xác định", "Chưa check-in", "Chưa check-out", 0, 0);
    }
}
