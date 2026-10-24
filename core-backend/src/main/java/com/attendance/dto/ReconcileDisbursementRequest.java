package com.attendance.dto;

import jakarta.validation.constraints.NotNull;

public record ReconcileDisbursementRequest(@NotNull Boolean success, String transactionId) {}
