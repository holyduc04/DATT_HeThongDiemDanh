package com.attendance.enums;

import java.util.Arrays;

/** Canonical role values persisted in users.role and carried by JWT authority. */
public enum UserRole {
    SUPER_ADMIN("ROLE_SUPER_ADMIN"),
    ADMIN("ROLE_ADMIN"),
    EXECUTIVE("ROLE_EXECUTIVE"),
    HR_OFFICER("ROLE_HR_OFFICER"),
    PAYROLL_OFFICER("ROLE_PAYROLL_OFFICER"),
    MANAGER("ROLE_MANAGER"),
    EMPLOYEE("ROLE_EMPLOYEE");

    private final String authority;

    UserRole(String authority) {
        this.authority = authority;
    }

    public String value() {
        return authority;
    }

    public static UserRole fromValue(String value) {
        if (value == null) {
            return EMPLOYEE;
        }
        String normalized = value.trim();
        return Arrays.stream(values())
                .filter(role -> role.authority.equalsIgnoreCase(normalized) || role.name().equalsIgnoreCase(normalized))
                .findFirst()
                .orElse(EMPLOYEE);
    }
}
