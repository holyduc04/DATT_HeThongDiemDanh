package com.attendance.module.chatbot.engine.learning;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Bộ lọc xóa sạch PII và giá trị động trước khi lưu bất kỳ tri thức nào vào kho tự học
 * (chatbot_exemplars / chatbot_response_patterns).
 */
@Component
public class PrivacyEntityScrubber {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}");
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("(?<!\\d)(?:0|\\+84)\\d{8,10}(?!\\d)");
    private static final Pattern ISO_DATE_PATTERN =
            Pattern.compile("\\b20\\d{2}-\\d{2}-\\d{2}\\b");
    private static final Pattern VN_DATE_PATTERN =
            Pattern.compile("\\b\\d{1,2}/\\d{1,2}(?:/20\\d{2})?\\b");
    private static final Pattern MONEY_PATTERN =
            Pattern.compile("(?iu)\\b\\d{1,3}(?:[.,]\\d{3})+\\s*(?:vnđ|vnd|đ)\\b|\\b\\d+(?:[.,]\\d+)?\\s*(?:triệu|trieu|tr|k)\\b");
    private static final Pattern TIME_PATTERN =
            Pattern.compile("(?iu)\\b\\d{1,2}[:h]\\d{2}\\b");

    public String scrubToPattern(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        String s = rawText.trim();
        s = EMAIL_PATTERN.matcher(s).replaceAll("{{EMAIL}}");
        s = PHONE_PATTERN.matcher(s).replaceAll("{{PHONE}}");
        s = ISO_DATE_PATTERN.matcher(s).replaceAll("{{DATE}}");
        s = VN_DATE_PATTERN.matcher(s).replaceAll("{{DATE}}");
        s = MONEY_PATTERN.matcher(s).replaceAll("{{AMOUNT}}");
        s = TIME_PATTERN.matcher(s).replaceAll("{{TIME}}");
        return s.replaceAll("\\s+", " ").trim();
    }

    public boolean containsRawPii(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return EMAIL_PATTERN.matcher(text).find() || PHONE_PATTERN.matcher(text).find();
    }
}
