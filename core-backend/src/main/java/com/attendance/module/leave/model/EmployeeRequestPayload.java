package com.attendance.module.leave.model;

import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.Shift;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Helper chuẩn hóa đọc/ghi JSON mở rộng trên cột payload_json của employee_requests. */
public final class EmployeeRequestPayload {

    private static final DateTimeFormatter TS_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .findAndRegisterModules()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private EmployeeRequestPayload() {
    }

    public record ShiftChangePayload(
            Long targetUserId,
            String targetUserName,
            Long currentShiftId,
            String currentShiftName,
            Long requestedShiftId,
            String requestedShiftName,
            String requestedShiftTime,
            Long targetScheduleId,
            Boolean peerAccepted,
            String peerAcceptedAt,
            Long approverId,
            String approverName,
            String rejectionReason
    ) {
        public static ShiftChangePayload empty() {
            return new ShiftChangePayload(null, null, null, null, null, null, null, null, false, null, null, null, null);
        }

        public ShiftChangePayload withPeerAccepted(boolean accepted, Timestamp acceptedAt) {
            return new ShiftChangePayload(
                    targetUserId, targetUserName, currentShiftId, currentShiftName,
                    requestedShiftId, requestedShiftName, requestedShiftTime, targetScheduleId,
                    accepted, formatTimestamp(acceptedAt), approverId, approverName, rejectionReason
            );
        }

        public ShiftChangePayload withApproved(User approver) {
            return new ShiftChangePayload(
                    targetUserId, targetUserName, currentShiftId, currentShiftName,
                    requestedShiftId, requestedShiftName, requestedShiftTime, targetScheduleId,
                    peerAccepted, peerAcceptedAt,
                    approver != null ? approver.getId() : approverId,
                    approver != null ? approver.getFullName() : approverName,
                    null
            );
        }

        public ShiftChangePayload withRejection(User approver, String reason) {
            return new ShiftChangePayload(
                    targetUserId, targetUserName, currentShiftId, currentShiftName,
                    requestedShiftId, requestedShiftName, requestedShiftTime, targetScheduleId,
                    peerAccepted, peerAcceptedAt,
                    approver != null ? approver.getId() : approverId,
                    approver != null ? approver.getFullName() : approverName,
                    reason
            );
        }
    }

    public record AttendanceCorrectionPayload(
            String requestedCheckInTime,
            String requestedCheckOutTime,
            Long approverId,
            String approverName,
            String rejectionReason
    ) {
        public static AttendanceCorrectionPayload empty() {
            return new AttendanceCorrectionPayload(null, null, null, null, null);
        }

        public Timestamp requestedCheckInTimestamp() {
            return parseTimestamp(requestedCheckInTime);
        }

        public Timestamp requestedCheckOutTimestamp() {
            return parseTimestamp(requestedCheckOutTime);
        }

        public LocalDateTime requestedCheckInLocalDateTime() {
            Timestamp ts = requestedCheckInTimestamp();
            return ts == null ? null : ts.toLocalDateTime();
        }

        public LocalDateTime requestedCheckOutLocalDateTime() {
            Timestamp ts = requestedCheckOutTimestamp();
            return ts == null ? null : ts.toLocalDateTime();
        }

        public AttendanceCorrectionPayload withDecision(User approver, String rejectionReason) {
            return new AttendanceCorrectionPayload(
                    requestedCheckInTime,
                    requestedCheckOutTime,
                    approver != null ? approver.getId() : approverId,
                    approver != null ? approver.getFullName() : approverName,
                    rejectionReason
            );
        }
    }

    public record AttendanceEffectItem(
            Long attendanceId,
            boolean createdForLeave,
            String previousStatus,
            String previousNote,
            String appliedNote
    ) {
    }

    public record LeavePayload(
            String type,
            String payPolicy,
            Boolean acceptUnpaidExcess,
            Boolean acceptUnpaidLeave,
            Boolean approvalEffectsRecorded,
            String rejectionReason,
            Long otShiftId,
            String otStartAt,
            String otEndAt,
            List<AttendanceEffectItem> attendanceEffects,
            Long leaveTypeId,
            String leaveTypeCode,
            String leaveTypeName,
            Boolean isPaid,
            BigDecimal salaryRate,
            Boolean deductAnnualLeave,
            Integer approvalTiers,
            Integer currentApprovalTier,
            Long tier1ApprovedBy,
            String tier1ApprovedAt
    ) {
        public LeavePayload(
                String type,
                String payPolicy,
                Boolean acceptUnpaidExcess,
                Boolean acceptUnpaidLeave,
                Boolean approvalEffectsRecorded,
                String rejectionReason,
                Long otShiftId,
                String otStartAt,
                String otEndAt,
                List<AttendanceEffectItem> attendanceEffects
        ) {
            this(type, payPolicy, acceptUnpaidExcess, acceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects,
                    null, null, null, null, null, null, null, null, null, null);
        }

        public static LeavePayload empty() {
            return new LeavePayload(null, null, false, false, false, null, null, null, null, List.of());
        }

        public List<AttendanceEffectItem> safeAttendanceEffects() {
            return attendanceEffects == null ? List.of() : attendanceEffects;
        }

        public LocalDateTime otStartLocalDateTime() {
            return parseLocalDateTime(otStartAt);
        }

        public LocalDateTime otEndLocalDateTime() {
            return parseLocalDateTime(otEndAt);
        }

        public int effectiveApprovalTiers() {
            return approvalTiers != null && approvalTiers >= 2 ? approvalTiers : 1;
        }

        public int effectiveCurrentTier() {
            return currentApprovalTier != null && currentApprovalTier >= 1 ? currentApprovalTier : 1;
        }

        public LeavePayload withPayPolicy(String newPayPolicy, String newType, boolean newAcceptUnpaidExcess, boolean newAcceptUnpaidLeave) {
            return new LeavePayload(
                    newType, newPayPolicy, newAcceptUnpaidExcess, newAcceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects,
                    leaveTypeId, leaveTypeCode, leaveTypeName, isPaid, salaryRate, deductAnnualLeave,
                    approvalTiers, currentApprovalTier, tier1ApprovedBy, tier1ApprovedAt
            );
        }

        public LeavePayload withLeaveTypeSnapshot(
                LeaveType leaveType,
                String newPayPolicy,
                String newType,
                boolean newAcceptUnpaidExcess,
                boolean newAcceptUnpaidLeave) {
            return new LeavePayload(
                    newType, newPayPolicy, newAcceptUnpaidExcess, newAcceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects,
                    leaveType != null ? leaveType.getId() : null,
                    leaveType != null ? leaveType.getTypeCode() : null,
                    leaveType != null ? leaveType.getTypeName() : null,
                    leaveType != null ? leaveType.getIsPaid() : null,
                    leaveType != null ? leaveType.getSalaryRate() : null,
                    leaveType != null ? leaveType.getDeductAnnualLeave() : null,
                    leaveType != null && leaveType.getApprovalTiers() != null ? leaveType.getApprovalTiers() : 1,
                    1,
                    null,
                    null
            );
        }

        public LeavePayload withTier1Approved(Long approverId, LocalDateTime approvedAt) {
            return new LeavePayload(
                    type, payPolicy, acceptUnpaidExcess, acceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects,
                    leaveTypeId, leaveTypeCode, leaveTypeName, isPaid, salaryRate, deductAnnualLeave,
                    approvalTiers, 2, approverId, formatLocalDateTime(approvedAt)
            );
        }

        public LeavePayload withAcceptUnpaidExcess(boolean value) {
            return new LeavePayload(
                    type, payPolicy, value, acceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects,
                    leaveTypeId, leaveTypeCode, leaveTypeName, isPaid, salaryRate, deductAnnualLeave,
                    approvalTiers, currentApprovalTier, tier1ApprovedBy, tier1ApprovedAt
            );
        }

        public LeavePayload withAcceptUnpaidLeave(boolean value) {
            return new LeavePayload(
                    type, payPolicy, acceptUnpaidExcess, value,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects,
                    leaveTypeId, leaveTypeCode, leaveTypeName, isPaid, salaryRate, deductAnnualLeave,
                    approvalTiers, currentApprovalTier, tier1ApprovedBy, tier1ApprovedAt
            );
        }

        public LeavePayload withApprovalDecision(boolean recorded, String newRejectionReason) {
            return new LeavePayload(
                    type, payPolicy, acceptUnpaidExcess, acceptUnpaidLeave,
                    recorded, newRejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects,
                    leaveTypeId, leaveTypeCode, leaveTypeName, isPaid, salaryRate, deductAnnualLeave,
                    approvalTiers, currentApprovalTier, tier1ApprovedBy, tier1ApprovedAt
            );
        }

        public LeavePayload withAddedEffect(AttendanceEffectItem effect) {
            List<AttendanceEffectItem> next = new ArrayList<>();
            if (attendanceEffects != null) {
                for (AttendanceEffectItem existing : attendanceEffects) {
                    if (existing != null && !Objects.equals(existing.attendanceId(), effect.attendanceId())) {
                        next.add(existing);
                    }
                }
            }
            next.add(effect);
            return new LeavePayload(
                    type, payPolicy, acceptUnpaidExcess, acceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, List.copyOf(next),
                    leaveTypeId, leaveTypeCode, leaveTypeName, isPaid, salaryRate, deductAnnualLeave,
                    approvalTiers, currentApprovalTier, tier1ApprovedBy, tier1ApprovedAt
            );
        }
    }

    public record LateIntakePayload(
            Integer attemptNo,
            Long periodId,
            String sourceKind,
            String requestKind,
            Long otShiftId,
            String otStartAt,
            String otEndAt,
            String intakeStatus,
            Long submittedBy,
            Long authorizedBy,
            String authorizedAt,
            String expiresAt,
            Integer openedRevision,
            String openedAt,
            Long sourceId,
            Long adjustmentCaseId
    ) {
        public static LateIntakePayload empty() {
            return new LateIntakePayload(1, null, null, null, null, null, null, "REQUESTED",
                    null, null, null, null, null, null, null, null);
        }

        public LocalDateTime otStartLocalDateTime() {
            return parseLocalDateTime(otStartAt);
        }

        public LocalDateTime otEndLocalDateTime() {
            return parseLocalDateTime(otEndAt);
        }

        public LocalDateTime authorizedAtLocalDateTime() {
            return parseLocalDateTime(authorizedAt);
        }

        public LocalDateTime expiresAtLocalDateTime() {
            return parseLocalDateTime(expiresAt);
        }

        public LocalDateTime openedAtLocalDateTime() {
            return parseLocalDateTime(openedAt);
        }

        public boolean isUnexpired(LocalDateTime now) {
            LocalDateTime exp = expiresAtLocalDateTime();
            LocalDateTime ref = now != null ? now : LocalDateTime.now();
            return exp != null && exp.isAfter(ref);
        }

        public LateIntakePayload withStatus(String newIntakeStatus) {
            return new LateIntakePayload(
                    attemptNo, periodId, sourceKind, requestKind, otShiftId, otStartAt, otEndAt,
                    newIntakeStatus, submittedBy, authorizedBy, authorizedAt, expiresAt,
                    openedRevision, openedAt, sourceId, adjustmentCaseId
            );
        }

        public LateIntakePayload withAuthorized(Long authorizerId, LocalDateTime at) {
            return new LateIntakePayload(
                    attemptNo, periodId, sourceKind, requestKind, otShiftId, otStartAt, otEndAt,
                    "AUTHORIZED", submittedBy, authorizerId, formatLocalDateTime(at), expiresAt,
                    openedRevision, openedAt, sourceId, adjustmentCaseId
            );
        }

        public LateIntakePayload withOpened(Integer revision, LocalDateTime openedTime, LocalDateTime newExpiresAt) {
            return new LateIntakePayload(
                    attemptNo, periodId, sourceKind, requestKind, otShiftId, otStartAt, otEndAt,
                    "OPENED", submittedBy, authorizedBy, authorizedAt, formatLocalDateTime(newExpiresAt),
                    revision, formatLocalDateTime(openedTime), sourceId, adjustmentCaseId
            );
        }

        public LateIntakePayload withSubmitted(Long newSourceId, Long newCaseId) {
            return new LateIntakePayload(
                    attemptNo, periodId, sourceKind, requestKind, otShiftId, otStartAt, otEndAt,
                    "SUBMITTED", submittedBy, authorizedBy, authorizedAt, expiresAt,
                    openedRevision, openedAt, newSourceId, newCaseId
            );
        }

        public static String toCoarseApprovalStatus(String intakeStatus) {
            if ("SUBMITTED".equalsIgnoreCase(intakeStatus)) {
                return "APPROVED";
            }
            if ("REJECTED".equalsIgnoreCase(intakeStatus)) {
                return "REJECTED";
            }
            if ("EXPIRED".equalsIgnoreCase(intakeStatus)) {
                return "CANCELLED";
            }
            return "PENDING";
        }
    }

    public static LateIntakePayload parseLateIntake(String json) {
        if (json == null || json.isBlank()) {
            return LateIntakePayload.empty();
        }
        try {
            LateIntakePayload parsed = OBJECT_MAPPER.readValue(json, LateIntakePayload.class);
            return parsed != null ? parsed : LateIntakePayload.empty();
        } catch (JsonProcessingException ex) {
            return LateIntakePayload.empty();
        }
    }

    public static ShiftChangePayload parseShiftChange(String json) {
        if (json == null || json.isBlank()) {
            return ShiftChangePayload.empty();
        }
        try {
            ShiftChangePayload parsed = OBJECT_MAPPER.readValue(json, ShiftChangePayload.class);
            return parsed != null ? parsed : ShiftChangePayload.empty();
        } catch (JsonProcessingException ex) {
            return ShiftChangePayload.empty();
        }
    }

    public static AttendanceCorrectionPayload parseCorrection(String json) {
        if (json == null || json.isBlank()) {
            return AttendanceCorrectionPayload.empty();
        }
        try {
            AttendanceCorrectionPayload parsed = OBJECT_MAPPER.readValue(json, AttendanceCorrectionPayload.class);
            return parsed != null ? parsed : AttendanceCorrectionPayload.empty();
        } catch (JsonProcessingException ex) {
            return AttendanceCorrectionPayload.empty();
        }
    }

    public static LeavePayload parseLeave(String json) {
        if (json == null || json.isBlank()) {
            return LeavePayload.empty();
        }
        try {
            LeavePayload parsed = OBJECT_MAPPER.readValue(json, LeavePayload.class);
            return parsed != null ? parsed : LeavePayload.empty();
        } catch (JsonProcessingException ex) {
            return LeavePayload.empty();
        }
    }

    public static String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không thể tuần tự hóa payload_json", ex);
        }
    }

    public static String formatTimestamp(Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        return timestamp.toLocalDateTime().format(TS_FORMATTER);
    }

    public static String formatLocalDateTime(LocalDateTime dateTime) {
        if (dateTime == null) {
            return null;
        }
        return dateTime.format(TS_FORMATTER);
    }

    public static LocalDateTime parseLocalDateTime(String raw) {
        Timestamp ts = parseTimestamp(raw);
        return ts == null ? null : ts.toLocalDateTime();
    }

    public static Timestamp parseTimestamp(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return Timestamp.valueOf(LocalDateTime.parse(trimmed, TS_FORMATTER));
        } catch (Exception ignored) {
        }
        try {
            return Timestamp.valueOf(LocalDateTime.parse(trimmed));
        } catch (Exception ignored) {
        }
        try {
            long epochMillis = Long.parseLong(trimmed);
            return Timestamp.from(Instant.ofEpochMilli(epochMillis));
        } catch (Exception ignored) {
        }
        try {
            return Timestamp.valueOf(LocalDateTime.ofInstant(Instant.parse(trimmed), ZoneId.systemDefault()));
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String formatShiftTime(Shift shift) {
        if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            return null;
        }
        String start = shift.getStartTime().toString();
        String end = shift.getEndTime().toString();
        return (start.length() >= 5 ? start.substring(0, 5) : start)
                + " - "
                + (end.length() >= 5 ? end.substring(0, 5) : end);
    }
}
