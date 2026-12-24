package com.attendance.module.chatbot.engine.validation;

/**
 * Kết quả kiểm tra trước khi dựng thẻ xác nhận hành động.
 */
public record ValidationResult(boolean allowed, String reason) {

    public static ValidationResult ok() {
        return new ValidationResult(true, null);
    }

    public static ValidationResult reject(String reason) {
        return new ValidationResult(false, reason);
    }
}
