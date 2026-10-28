package com.attendance.module.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RetryDisbursementRequest(
        @NotBlank @Size(max = 500) String reason) {}
