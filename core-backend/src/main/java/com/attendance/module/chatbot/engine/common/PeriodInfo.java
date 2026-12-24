package com.attendance.module.chatbot.engine.common;

/**
 * Thông tin trạng thái kỳ thực tế từ DB (kỳ phép năm, kỳ chấm công, kỳ lương).
 */
public record PeriodInfo(
        boolean exists,
        boolean blocked,
        String dbStatus,
        String message
) {
    public static PeriodInfo open(String dbStatus) {
        return new PeriodInfo(true, false, dbStatus, null);
    }

    public static PeriodInfo missing(boolean blocked, String message) {
        return new PeriodInfo(false, blocked, null, message);
    }

    public static PeriodInfo locked(String dbStatus, String message) {
        return new PeriodInfo(true, true, dbStatus, message);
    }
}
