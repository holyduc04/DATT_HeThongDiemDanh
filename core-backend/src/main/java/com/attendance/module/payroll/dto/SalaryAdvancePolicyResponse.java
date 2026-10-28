package com.attendance.module.payroll.dto;

import com.attendance.module.payroll.model.SalaryAdvance;

import java.time.LocalDate;

public record SalaryAdvancePolicyResponse(
        Long id, LocalDate effectiveFrom, LocalDate effectiveTo,
        Long maxPerRequest, Long maxPerMonth, String sourceNote, Long createdBy) { }
