package com.attendance.enums;

/**
 * Chế độ lịch làm việc của nhân sự để phân tách tường minh giữa
 * "Ngày nghỉ theo ca xoay" và "Ngày làm việc chưa phân ca".
 */
public enum WorkScheduleMode {
    /** Khối hành chính / lịch chuẩn công ty: nghĩa vụ đi làm quyết định bởi đỉnh Stack EffectiveDayRule. */
    STANDARD_FIXED,
    /** Khối ca xoay / phân ca linh hoạt: ngày không có ca trong kỳ đã phát hành lịch là ngày nghỉ xoay ca. */
    ROTATING_ROSTER
}
