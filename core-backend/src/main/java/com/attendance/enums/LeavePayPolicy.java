package com.attendance.enums;

/** Mã xử lý công, lương và BHXH do HR quyết định; không phải lý do nhân viên nhập. */
public enum LeavePayPolicy {
    NGHI_PHEP,
    NGHI_KHONG_LUONG,
    NGHI_OM,
    CHAM_CON_OM,
    THAI_SAN,
    DUONG_SUC,
    VIEC_RIENG_HUONG_LUONG;

    public String value() { return name(); }
}
