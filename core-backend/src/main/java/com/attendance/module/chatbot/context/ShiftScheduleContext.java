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

    public CheckInEligibility evaluate(LocalTime checkInTime) {
        if (shift == null) {
            return CheckInEligibility.NO_SHIFT;
        }
        LocalTime workingStart = shift.getStartTime();
        LocalTime workingEnd = shift.getEndTime();
        LocalTime graceDeadline = workingStart.plusMinutes(gracePeriodMinutes);
        boolean isOvernight = workingEnd.isBefore(workingStart);

        if (!isOvernight) {
            if (checkInTime.isAfter(workingEnd)) {
                return CheckInEligibility.OUT_OF_SHIFT;
            }
            if (checkInTime.isBefore(workingStart)) {
                return CheckInEligibility.EARLY_VALID;
            }
            if (!checkInTime.isAfter(graceDeadline)) {
                return CheckInEligibility.ON_TIME_WITHIN_GRACE;
            }
            return CheckInEligibility.LATE;
        } else {
            if (checkInTime.isAfter(workingEnd) && checkInTime.isBefore(workingStart)) {
                return CheckInEligibility.OUT_OF_SHIFT;
            }
            if (!checkInTime.isAfter(graceDeadline) && !checkInTime.isBefore(workingStart.minusMinutes(120))) {
                return CheckInEligibility.ON_TIME_WITHIN_GRACE;
            }
            return CheckInEligibility.LATE;
        }
    }
}
