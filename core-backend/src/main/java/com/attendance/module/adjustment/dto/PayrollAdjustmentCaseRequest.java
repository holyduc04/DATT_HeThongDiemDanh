package com.attendance.module.adjustment.dto;

public record PayrollAdjustmentCaseRequest(
        Long userId,
        Integer month,
        Integer year,
        SourceKind sourceKind,
        Long sourceId,
        CaseKind caseKind,
        String reason) {
    public enum SourceKind { LEAVE, ATTENDANCE_CORRECTION, SALARY_ADVANCE }
    public enum CaseKind { LATE_REQUEST, CANCEL_APPROVED, LATE_BANK_RESULT }
}
