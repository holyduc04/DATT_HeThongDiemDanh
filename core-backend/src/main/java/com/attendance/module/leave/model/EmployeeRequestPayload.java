package com.attendance.module.leave.model;

import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.Shift;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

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
            List<AttendanceEffectItem> attendanceEffects
    ) {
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

        public LeavePayload withPayPolicy(String newPayPolicy, String newType, boolean newAcceptUnpaidExcess, boolean newAcceptUnpaidLeave) {
            return new LeavePayload(
                    newType, newPayPolicy, newAcceptUnpaidExcess, newAcceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects
            );
        }

        public LeavePayload withAcceptUnpaidExcess(boolean value) {
            return new LeavePayload(
                    type, payPolicy, value, acceptUnpaidLeave,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects
            );
        }

        public LeavePayload withAcceptUnpaidLeave(boolean value) {
            return new LeavePayload(
                    type, payPolicy, acceptUnpaidExcess, value,
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects
            );
        }

        public LeavePayload withApprovalDecision(boolean recorded, String newRejectionReason) {
            return new LeavePayload(
                    type, payPolicy, acceptUnpaidExcess, acceptUnpaidLeave,
                    recorded, newRejectionReason, otShiftId, otStartAt, otEndAt, attendanceEffects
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
                    approvalEffectsRecorded, rejectionReason, otShiftId, otStartAt, otEndAt, List.copyOf(next)
            );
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
