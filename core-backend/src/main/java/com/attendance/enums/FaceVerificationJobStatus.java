package com.attendance.enums;

public enum FaceVerificationJobStatus {
    PENDING_PUBLISH,
    QUEUED,
    PROCESSING,
    VERIFIED_MATCH,
    APPLIED,
    FAILED_VERIFY,
    SPOOF_REJECTED,
    FAILED_SYSTEM,
    MANUALLY_OVERRIDDEN
}
