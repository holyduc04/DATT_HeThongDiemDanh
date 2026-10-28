package com.attendance.enums;

/** Cách tính lương cho đơn xin nghỉ; lý do nghỉ luôn là văn bản tự do. */
public enum LeavePayPolicy {
    NGHI_PHEP,
    NGHI_KHONG_LUONG;

    public String value() { return name(); }
}
