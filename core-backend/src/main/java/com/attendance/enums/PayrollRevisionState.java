package com.attendance.enums;

public enum PayrollRevisionState implements PersistedStatus {
    DRAFT,
    CALCULATED,
    VERIFIED,
    APPROVED,
    PAID,
    INVALIDATED
}
