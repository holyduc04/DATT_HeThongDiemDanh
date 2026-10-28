package com.attendance.module.leave.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class WorkingDayService {

    private final List<DayOfWeek> workingDays;

    public WorkingDayService(@Value("${attendance.working-days:1,2,3,4,5,6}") String workingDaysProp) {
        this.workingDays = Arrays.stream(workingDaysProp.split(","))
                .map(String::trim)
                .map(Integer::parseInt)
                .map(DayOfWeek::of)
                .collect(Collectors.toList());
    }

    public boolean isWorkingDay(LocalDate date) {
        return workingDays.contains(date.getDayOfWeek());
    }
}
