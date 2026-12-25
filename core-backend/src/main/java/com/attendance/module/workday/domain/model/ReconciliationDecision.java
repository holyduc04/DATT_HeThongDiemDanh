package com.attendance.module.workday.domain.model;

/**
 * Quyết định đối soát tự động của lõi Domain cho từng ca làm việc.
 */
public enum ReconciliationDecision {
    NONE,
    MARK_ABSENT,
    CONVERT_REJECTED_TO_ABSENT,
    MARK_FORGOT_CHECKOUT
}
