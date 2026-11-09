package com.attendance.module.chatbot.service.handler;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.context.PayrollSummaryContext;
import com.attendance.module.chatbot.context.UserInquiryContext;
import com.attendance.module.chatbot.dto.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Collections;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handler chuyên trách xử lý các câu hỏi về Lương, Mức lương cơ bản & Phiếu lương (Domain PAYROLL).
 * Tuân thủ Rule 9: Không hiển thị Mã NV cạnh họ tên.
 */
@Slf4j
@Component
@Order(45)
public class PersonalPayrollHandler implements InquiryDomainHandler {

    private static final DecimalFormat VN_CURRENCY_FORMAT;
    static {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.getDefault());
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        VN_CURRENCY_FORMAT = new DecimalFormat("#,##0", symbols);
    }

    public static String formatCurrency(double amount) {
        synchronized (VN_CURRENCY_FORMAT) {
            return VN_CURRENCY_FORMAT.format(amount) + " VNĐ";
        }
    }

    private static final Pattern TRIEU_PATTERN = Pattern.compile("(?i)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:triệu|tr)\\b");
    private static final Pattern FULL_AMOUNT_PATTERN = Pattern.compile("(?i)\\b(\\d{1,3}(?:[.,]\\d{3})+|\\d{7,10})\\s*(?:vnđ|vnd|đ)?\\b");

    @Override
    public boolean canHandle(UserInquiryContext context) {
        if (!context.subject().isSelf()) {
            return false;
        }
        return context.activeDomains().contains(BusinessDomain.PAYROLL);
    }

    @Override
    public ChatResponse handle(UserInquiryContext context) {
        String fullName = context.currentUser() != null && context.currentUser().getFullName() != null
                ? context.currentUser().getFullName()
                : "Cán bộ nhân viên";

        PayrollSummaryContext payroll = context.payroll();
        Optional<Double> baseSalaryOpt = payroll.baseSalary();
        Optional<Double> claimedSalaryOpt = extractClaimedAmount(context.rawMessage());

        String reply;
        if (baseSalaryOpt.isEmpty()) {
            reply = String.format(
                    "Chào %s,\n\nThông tin kỳ lương tháng %d/%d của bạn:\n"
                            + "- Tiến độ ngày công: **%.1f/%.1f ngày công chuẩn**.\n"
                            + "- Trạng thái kỳ lương: **%s (chưa chốt sổ cuối tháng)**.\n"
                            + "- Mức lương cơ bản theo hợp đồng: Chưa được cập nhật trên hồ sơ hệ thống.\n\n"
                            + "👉 Bạn có thể liên hệ Phòng Kế toán - Tài chính hoặc Phòng Nhân sự để được hỗ trợ cập nhật hợp đồng và giải đáp chi tiết bảng lương.",
                    fullName,
                    payroll.month(),
                    payroll.year(),
                    payroll.actualWorkingDays(),
                    payroll.standardWorkingDays(),
                    payroll.status()
            );
        } else {
            double actualSalary = baseSalaryOpt.get();
            if (claimedSalaryOpt.isPresent()) {
                double claimed = claimedSalaryOpt.get();
                if (Math.abs(claimed - actualSalary) < 1000) {
                    reply = String.format(
                            "Chào %s,\n\nChính xác bạn nhé! Mức lương cơ bản hiện tại của bạn trên hệ thống là **%s**.",
                            fullName,
                            formatCurrency(actualSalary)
                    );
                } else {
                    reply = String.format(
                            "Chào %s,\n\nThông tin chưa chính xác bạn nhé! Theo hồ sơ hợp đồng hiện hành trên hệ thống, mức lương cơ bản của bạn là **%s** (chứ không phải %s).",
                            fullName,
                            formatCurrency(actualSalary),
                            formatCurrency(claimed)
                    );
                }
            } else {
                reply = String.format(
                        "Chào %s,\n\nTheo hồ sơ hợp đồng hiện hành trên hệ thống, mức lương cơ bản của bạn là **%s**.\n"
                                + "*(Số liệu được trích xuất trực tiếp từ hồ sơ lương & hợp đồng lao động)*",
                        fullName,
                        formatCurrency(actualSalary)
                );
            }
        }

        return ChatResponse.builder()
                .reply(reply)
                .fallback(false)
                .sources(Collections.emptyList())
                .build();
    }

    public static Optional<Double> extractClaimedAmount(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }

        // 1. Dạng "20 triệu", "15.5 triệu", "18 tr"
        Matcher trieuMatcher = TRIEU_PATTERN.matcher(message);
        if (trieuMatcher.find()) {
            try {
                String valStr = trieuMatcher.group(1).replace(',', '.');
                double millions = Double.parseDouble(valStr);
                return Optional.of(millions * 1_000_000.0);
            } catch (Exception ignored) {}
        }

        // 2. Dạng "20.000.000", "20,000,000", "20000000"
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

    @Override
    public int getOrder() {
        return 45;
    }
}
