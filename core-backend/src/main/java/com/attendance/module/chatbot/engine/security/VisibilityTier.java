package com.attendance.module.chatbot.engine.security;

/**
 * Hai tầng hiển thị trên mỗi Domain:
 * - PUBLIC: Ai trong công ty cũng xem được của bất kỳ đối tượng nào (Tên, Email công ty, Phòng ban, Chi nhánh, Quản lý trực tiếp, Khung giờ ca chuẩn, Công chuẩn).
 * - PROTECTED: Dữ liệu cá nhân nhạy cảm, chỉ truy xuất nếu có Grant hiệu lực từ DataScopeService (Giờ check-in/out, Lịch ca cá nhân, Lương, Phép, Đơn từ).
 */
public enum VisibilityTier {
    PUBLIC,
    PROTECTED
}
