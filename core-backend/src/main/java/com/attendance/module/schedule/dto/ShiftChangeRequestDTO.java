package com.attendance.module.schedule.dto;

import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Date;
import java.sql.Timestamp;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShiftChangeRequestDTO {
    private Long id;
    private Long userId;
    private String userName;
    private Long targetUserId;
    private String targetUserName;
    private String employeeCode;
    private String department;
    private Date targetDate;
    private Long currentShiftId;
    private String currentShiftName;
    private Long requestedShiftId;
    private String requestedShiftName;
    private String requestedShiftTime;
    private String reason;
    private String status;
    private Boolean peerAccepted;
    private Timestamp peerAcceptedAt;
    private String approverName;
    private String rejectionReason;
    private Timestamp createdAt;

    public static ShiftChangeRequestDTO fromEntity(EmployeeRequest entity) {
        if (entity == null) {
            return null;
        }
        EmployeeRequestPayload.ShiftChangePayload payload =
                EmployeeRequestPayload.parseShiftChange(entity.getPayloadJson());

        return ShiftChangeRequestDTO.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getId() : null)
                .userName(entity.getUser() != null ? entity.getUser().getFullName() : null)
                .targetUserId(payload.targetUserId())
                .targetUserName(payload.targetUserName())
                .employeeCode(entity.getUser() != null ? entity.getUser().getEmployeeCode() : null)
                .department(entity.getUser() != null ? entity.getUser().getDepartment() : null)
                .targetDate(entity.getStartDate())
                .currentShiftId(payload.currentShiftId())
                .currentShiftName(payload.currentShiftName() != null ? payload.currentShiftName() : "Mặc định")
                .requestedShiftId(payload.requestedShiftId())
                .requestedShiftName(payload.requestedShiftName())
                .requestedShiftTime(payload.requestedShiftTime())
                .reason(entity.getReason())
                .status(entity.getStatus() != null ? entity.getStatus().value() : null)
                .peerAccepted(Boolean.TRUE.equals(payload.peerAccepted()))
                .peerAcceptedAt(EmployeeRequestPayload.parseTimestamp(payload.peerAcceptedAt()))
                .approverName(payload.approverName())
                .rejectionReason(payload.rejectionReason())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
