package com.attendance.enums;

import java.util.Arrays;

/** Trạng thái chung cho đơn từ và quy trình phê duyệt. */
public enum ApprovalStatus implements PersistedStatus {
    PENDING("PENDING"),
    APPROVED("APPROVED"),
    REJECTED("REJECTED"),
    CANCELLED("CANCELLED"),
    EXPIRED("EXPIRED");

    public static final String PENDING_CODE = "PENDING";
    public static final String APPROVED_CODE = "APPROVED";
    public static final String REJECTED_CODE = "REJECTED";
    public static final String EXPIRED_CODE = "EXPIRED";

    private final String value;

    ApprovalStatus(String value) { this.value = value; }

    public String value() { return value; }

    public static ApprovalStatus fromValue(String value) {
        return Arrays.stream(values())
                .filter(status -> status.value.equalsIgnoreCase(value))
                .findFirst()
                .orElse(PENDING);
    }
}
