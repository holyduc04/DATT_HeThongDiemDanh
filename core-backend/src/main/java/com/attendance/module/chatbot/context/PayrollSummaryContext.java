package com.attendance.module.chatbot.context;

import java.util.Optional;

/**
 * Ngữ cảnh tóm tắt kỳ lương và công chuẩn theo Domain PAYROLL.
 */
public record PayrollSummaryContext(
        int month,
        int year,
        double standardWorkingDays,
        double actualWorkingDays,
        String status,
        Optional<Double> baseSalary,
        Optional<Double> netSalary
) {
    public static PayrollSummaryContext empty() {
        return new PayrollSummaryContext(0, 0, 0.0, 0.0, "Chưa có kỳ lương", Optional.empty(), Optional.empty());
    }
}
