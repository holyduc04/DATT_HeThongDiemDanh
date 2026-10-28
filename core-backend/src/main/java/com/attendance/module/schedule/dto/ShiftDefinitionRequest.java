package com.attendance.module.schedule.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalTime;

public record ShiftDefinitionRequest(
        @NotBlank String shiftName,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime) {}
