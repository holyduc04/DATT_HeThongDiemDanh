package com.attendance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateDisbursementOrderRequest(@NotNull @Positive Long payrollRevisionId) {}
