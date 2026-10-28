package com.attendance.module.schedule.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CapacityUpdateRequest(@NotNull @Min(0) Integer maxSlots) {}
