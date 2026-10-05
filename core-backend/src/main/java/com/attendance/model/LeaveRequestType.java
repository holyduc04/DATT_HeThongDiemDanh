package com.attendance.model;

public enum LeaveRequestType {
    NGHI_PHEP("NGHI_PHEP"),
    OT("OT");

    public static final String NGHI_PHEP_CODE = "NGHI_PHEP";
    public static final String OT_CODE = "OT";

    private final String value;

    LeaveRequestType(String value) { this.value = value; }

    public String value() { return value; }
}
