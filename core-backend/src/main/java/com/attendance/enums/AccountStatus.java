package com.attendance.enums;

import java.util.Arrays;

/** Trạng thái dùng cho tài khoản và các danh mục có vòng đời bật/tắt. */
public enum AccountStatus implements PersistedStatus {
    ACTIVE("ACTIVE"),
    INACTIVE("INACTIVE");

    public static final String ACTIVE_CODE = "ACTIVE";
    public static final String INACTIVE_CODE = "INACTIVE";

    private final String value;

    AccountStatus(String value) { this.value = value; }

    public String value() { return value; }

    public static AccountStatus fromValue(String value) {
        return Arrays.stream(values())
                .filter(status -> status.value.equalsIgnoreCase(value))
                .findFirst()
                .orElse(INACTIVE);
    }
}
