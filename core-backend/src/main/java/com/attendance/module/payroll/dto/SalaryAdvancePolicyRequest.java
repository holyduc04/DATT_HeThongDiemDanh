package com.attendance.module.payroll.dto;

import com.attendance.module.payroll.model.SalaryAdvance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;

public record SalaryAdvancePolicyRequest(
        @NotNull LocalDate effectiveFrom,
        LocalDate effectiveTo,
        @NotNull @Positive Long maxPerRequest,
        @NotNull @Positive Long maxPerMonth,
        @NotBlank String sourceNote) { }
