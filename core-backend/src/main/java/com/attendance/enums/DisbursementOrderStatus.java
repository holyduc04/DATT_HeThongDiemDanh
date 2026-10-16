package com.attendance.enums;

public enum DisbursementOrderStatus implements PersistedStatus {
    DRAFT, SIGNED, EXPORTED_PENDING_RECONCILIATION, PROCESSING, SUCCESS, FAILED
}
