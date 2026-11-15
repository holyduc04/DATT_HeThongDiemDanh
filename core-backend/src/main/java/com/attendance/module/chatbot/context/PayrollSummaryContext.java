package com.attendance.module.chatbot.context;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final DecimalFormat VN_CURRENCY_FORMAT;
    static {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.getDefault());
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        VN_CURRENCY_FORMAT = new DecimalFormat("#,##0", symbols);
    }

    private static final Pattern TRIEU_PATTERN = Pattern.compile("(?i)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:triệu|tr)\\b");
    private static final Pattern FULL_AMOUNT_PATTERN = Pattern.compile("(?i)\\b(\\d{1,3}(?:[.,]\\d{3})+|\\d{7,10})\\s*(?:vnđ|vnd|đ)?\\b");

    public static PayrollSummaryContext empty() {
        return new PayrollSummaryContext(0, 0, 0.0, 0.0, "Chưa có kỳ lương", Optional.empty(), Optional.empty());
    }

    public static String formatCurrency(double amount) {
        synchronized (VN_CURRENCY_FORMAT) {
            return VN_CURRENCY_FORMAT.format(amount) + " VNĐ";
        }
    }

    public static Optional<Double> extractClaimedAmount(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        Matcher trieuMatcher = TRIEU_PATTERN.matcher(message);
        if (trieuMatcher.find()) {
            try {
                String valStr = trieuMatcher.group(1).replace(',', '.');
                return Optional.of(Double.parseDouble(valStr) * 1_000_000.0);
            } catch (Exception ignored) {}
        }
        Matcher fullMatcher = FULL_AMOUNT_PATTERN.matcher(message);
        if (fullMatcher.find()) {
            try {
                String clean = fullMatcher.group(1).replaceAll("[.,]", "");
                double amount = Double.parseDouble(clean);
                if (amount >= 100_000) {
                    return Optional.of(amount);
                }
            } catch (Exception ignored) {}
        }
        return Optional.empty();
    }
}
