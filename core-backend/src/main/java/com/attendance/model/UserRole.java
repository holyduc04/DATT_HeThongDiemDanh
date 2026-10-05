package com.attendance.model;

import java.util.Arrays;

/** Canonical role values persisted in users.role and carried by JWT authority. */
public enum UserRole {
    ADMIN("ROLE_ADMIN"),
    EXECUTIVE("ROLE_EXECUTIVE"),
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
        return Arrays.stream(values())
                .filter(role -> role.authority.equalsIgnoreCase(value))
                .findFirst()
                .orElse(EMPLOYEE);
    }
}
