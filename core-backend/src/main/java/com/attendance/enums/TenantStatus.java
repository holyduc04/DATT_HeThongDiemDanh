package com.attendance.enums;

import java.util.Arrays;

/** Vòng đời vận hành của một doanh nghiệp/tenant. */
public enum TenantStatus implements PersistedStatus {
    ACTIVE,
    LOCKED,
    INACTIVE;

    public static TenantStatus fromValue(String value) {
        return Arrays.stream(values())
                .filter(status -> status.name().equalsIgnoreCase(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Trạng thái tenant không hợp lệ: " + value));
    }
}
