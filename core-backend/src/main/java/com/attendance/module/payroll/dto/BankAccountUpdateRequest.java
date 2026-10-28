package com.attendance.module.payroll.dto;

public record BankAccountUpdateRequest(
        String bankAccountNumber,
        String bankAccountName,
        String bankName,
        String bankBin) {
}
