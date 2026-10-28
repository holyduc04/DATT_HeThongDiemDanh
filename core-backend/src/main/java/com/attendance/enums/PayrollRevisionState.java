package com.attendance.enums;

public enum PayrollRevisionState implements PersistedStatus {
    DRAFT,
    CALCULATED,
    VERIFIED,
    HR_CONFIRMED,
    APPROVED,
    PAID,
    INVALIDATED
}
