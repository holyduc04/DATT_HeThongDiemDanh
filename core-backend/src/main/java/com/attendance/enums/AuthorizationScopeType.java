package com.attendance.enums;

import java.util.Arrays;

/**
 * Canonical scopes used to evaluate a permission grant. Persisted values stay
 * compatible with the existing authorization_scopes table.
 */
public enum AuthorizationScopeType {
    SELF("SCOPE_SELF"),
    DEPT_DIRECT("SCOPE_DEPT_DIRECT"),
    UNIT_TREE("SCOPE_UNIT_TREE"),
    ASSIGNED_BRANCH("SCOPE_ASSIGNED_BRANCH"),
    TENANT("SCOPE_TENANT");

    private final String value;

    AuthorizationScopeType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static AuthorizationScopeType fromValue(String value) {
        return Arrays.stream(values())
                .filter(scope -> scope.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Scope không hợp lệ: " + value));
    }
}
