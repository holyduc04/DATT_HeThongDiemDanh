package com.attendance.module.chatbot.context;

public enum CheckInEligibility {
    NO_SHIFT,
    EARLY_VALID,            // Sớm hơn giờ bắt đầu ca -> Điểm danh hợp lệ, tính Đúng giờ
    ON_TIME_WITHIN_GRACE,   // Trong khoảng thời gian ân hạn linh hoạt -> Đúng giờ
    LATE,                   // Sau giờ ân hạn -> Đi muộn
    OUT_OF_SHIFT            // Sau giờ tan ca -> Ngoài ca làm việc
}
