package com.attendance.enums;

public enum LeaveRequestType {
    NGHI_PHEP("NGHI_PHEP"),
    NGHI_KHONG_LUONG("NGHI_KHONG_LUONG"),
    OT("OT");

    public static final String NGHI_PHEP_CODE = "NGHI_PHEP";
    public static final String NGHI_KHONG_LUONG_CODE = "NGHI_KHONG_LUONG";
    public static final String OT_CODE = "OT";

    private final String value;

    LeaveRequestType(String value) { this.value = value; }

    public String value() { return value; }
}
