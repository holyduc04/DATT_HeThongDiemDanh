package com.attendance.module.chatbot.context;

import com.attendance.module.schedule.model.Shift;
import java.time.LocalTime;

public record ShiftScheduleContext(
        Shift shift,
        int gracePeriodMinutes
) {
    public boolean hasShift() {
        return shift != null;
    }

    public static ShiftScheduleContext empty() {
        return new ShiftScheduleContext(null, 15);
    }

    /**
     * Cửa sổ thời gian (Time Window) của ca làm việc tại thời điểm check-in.
     */
    public record CheckInWindow(
            boolean hasShift,
            LocalTime windowStart,
            LocalTime graceDeadline,
            LocalTime windowEnd,
            boolean overnight,
            boolean beforeWindow,
            boolean withinGraceWindow,
            boolean withinShiftWindow,
            boolean afterWindow
    ) {
    }

    public CheckInWindow evaluateWindow(LocalTime checkInTime) {
        if (shift == null) {
            return new CheckInWindow(false, null, null, null, false, false, false, false, false);
        }
        LocalTime workingStart = shift.getStartTime();
        LocalTime workingEnd = shift.getEndTime();
        LocalTime graceDeadline = workingStart.plusMinutes(gracePeriodMinutes);
        boolean overnight = workingEnd.isBefore(workingStart);

        if (!overnight) {
            boolean beforeWindow = checkInTime.isBefore(workingStart);
            boolean afterWindow = checkInTime.isAfter(workingEnd);
            boolean withinShiftWindow = !beforeWindow && !afterWindow;
            boolean withinGraceWindow = !beforeWindow && !afterWindow && !checkInTime.isAfter(graceDeadline);
            return new CheckInWindow(true, workingStart, graceDeadline, workingEnd, false,
                    beforeWindow, withinGraceWindow, withinShiftWindow, afterWindow);
        }

        boolean inOvernightWindow = !checkInTime.isBefore(workingStart) || !checkInTime.isAfter(workingEnd);
        boolean afterWindow = !inOvernightWindow;
        boolean graceWrapsMidnight = graceDeadline.isBefore(workingStart);
        boolean withinGraceWindow = graceWrapsMidnight
                ? (!checkInTime.isBefore(workingStart) || !checkInTime.isAfter(graceDeadline))
                : (!checkInTime.isBefore(workingStart) && !checkInTime.isAfter(graceDeadline));
        return new CheckInWindow(true, workingStart, graceDeadline, workingEnd, true,
                false, withinGraceWindow, inOvernightWindow, afterWindow);
    }
}
