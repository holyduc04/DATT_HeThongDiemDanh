package com.attendance.dto;

public record BankAccountUpdateRequest(
        String bankAccountNumber,
        String bankAccountName,
        String bankName,
        String bankBin) {
}
