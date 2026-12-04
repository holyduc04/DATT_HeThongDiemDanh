package com.attendance.module.attendance.dto;

import com.attendance.enums.ApprovalStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import io.swagger.v3.oas.annotations.media.Schema;

import java.sql.Date;
import java.sql.Timestamp;

/** A bounded read projection for the correction approval queue, never a JPA graph. */
public record AttendanceCorrectionResponseDTO(
        Long id,
        CorrectionUserSummary user,
        CorrectionAttendanceSummary attendance,
        Date targetDate,
        Timestamp requestedCheckInTime,
        Timestamp requestedCheckOutTime,
        String reason,
        @Schema(implementation = ApprovalStatus.class) String status,
        CorrectionUserSummary approver,
        String rejectionReason,
        Timestamp createdAt) {

    public static AttendanceCorrectionResponseDTO fromEntity(EmployeeRequest correction) {
        if (correction == null) {
            return null;
        }
        EmployeeRequestPayload.AttendanceCorrectionPayload payload =
                EmployeeRequestPayload.parseCorrection(correction.getPayloadJson());
        CorrectionUserSummary approverSummary =
                (payload.approverId() == null && payload.approverName() == null)
                        ? null
                        : new CorrectionUserSummary(payload.approverId(), payload.approverName());

        return new AttendanceCorrectionResponseDTO(
                correction.getId(),
                CorrectionUserSummary.fromEntity(correction.getUser()),
                CorrectionAttendanceSummary.fromEntity(correction.getAttendance()),
                correction.getStartDate(),
                payload.requestedCheckInTimestamp(),
                payload.requestedCheckOutTimestamp(),
                correction.getReason(),
                correction.getStatus() == null ? null : correction.getStatus().value(),
                approverSummary,
                payload.rejectionReason(),
                correction.getCreatedAt());
    }

    public record CorrectionUserSummary(Long id, String fullName) {
        private static CorrectionUserSummary fromEntity(User user) {
            return user == null ? null : new CorrectionUserSummary(user.getId(), user.getFullName());
        }
    }

    public record CorrectionAttendanceSummary(
            Long id, Date date, Timestamp checkInTime, Timestamp checkOutTime) {
        private static CorrectionAttendanceSummary fromEntity(Attendance attendance) {
            return attendance == null ? null : new CorrectionAttendanceSummary(
                    attendance.getId(), attendance.getDate(),
                    attendance.getCheckInTime(), attendance.getCheckOutTime());
        }
    }
}
