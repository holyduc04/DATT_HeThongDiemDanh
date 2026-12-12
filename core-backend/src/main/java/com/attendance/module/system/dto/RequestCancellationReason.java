package com.attendance.module.system.dto;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;

/**
 * Payload tùy chọn khi người gửi chủ động thu hồi đơn đã nộp.
 */
public record RequestCancellationReason(String reason) {

    public String normalizedReason() {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.trim();
        if (trimmed.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Lý do thu hồi tối đa 500 ký tự");
        }
        return trimmed;
    }
}
