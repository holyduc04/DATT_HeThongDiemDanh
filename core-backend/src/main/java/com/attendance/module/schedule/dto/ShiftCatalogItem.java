package com.attendance.module.schedule.dto;

import com.attendance.module.schedule.model.Shift;
import java.time.LocalTime;

public record ShiftCatalogItem(Long id, String shiftName, LocalTime startTime, LocalTime endTime) {
    public static ShiftCatalogItem from(Shift shift) {
        return new ShiftCatalogItem(shift.getId(), shift.getShiftName(), shift.getStartTime(), shift.getEndTime());
    }
}
