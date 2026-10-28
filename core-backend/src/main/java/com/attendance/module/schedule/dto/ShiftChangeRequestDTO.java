package com.attendance.module.schedule.dto;

import com.attendance.module.schedule.model.ShiftChangeRequest;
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

    public static ShiftChangeRequestDTO fromEntity(ShiftChangeRequest entity) {
        if (entity == null) {
            return null;
        }

        String shiftTime = null;
        if (entity.getRequestedShift() != null) {
            String start = entity.getRequestedShift().getStartTime() != null ? entity.getRequestedShift().getStartTime().toString().substring(0, 5) : "";
            String end = entity.getRequestedShift().getEndTime() != null ? entity.getRequestedShift().getEndTime().toString().substring(0, 5) : "";
            shiftTime = start + " - " + end;
        }

        return ShiftChangeRequestDTO.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getId() : null)
                .userName(entity.getUser() != null ? entity.getUser().getFullName() : null)
                .targetUserId(entity.getTargetUser() != null ? entity.getTargetUser().getId() : null)
                .targetUserName(entity.getTargetUser() != null ? entity.getTargetUser().getFullName() : null)
                .employeeCode(entity.getUser() != null ? entity.getUser().getEmployeeCode() : null)
                .department(entity.getUser() != null ? entity.getUser().getDepartment() : null)
                .targetDate(entity.getTargetDate())
                .currentShiftId(entity.getCurrentShift() != null ? entity.getCurrentShift().getId() : null)
                .currentShiftName(entity.getCurrentShift() != null ? entity.getCurrentShift().getShiftName() : "Mặc định")
                .requestedShiftId(entity.getRequestedShift() != null ? entity.getRequestedShift().getId() : null)
                .requestedShiftName(entity.getRequestedShift() != null ? entity.getRequestedShift().getShiftName() : null)
                .requestedShiftTime(shiftTime)
                .reason(entity.getReason())
                .status(entity.getStatus().value())
                .peerAccepted(entity.getPeerAccepted())
                .peerAcceptedAt(entity.getPeerAcceptedAt())
                .approverName(entity.getApprover() != null ? entity.getApprover().getFullName() : null)
                .rejectionReason(entity.getRejectionReason())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
