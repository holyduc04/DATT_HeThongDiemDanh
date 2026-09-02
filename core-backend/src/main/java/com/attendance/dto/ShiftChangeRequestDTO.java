package com.attendance.dto;

import com.attendance.model.ShiftChangeRequest;
import lombok.Data;

import java.sql.Date;
import java.sql.Timestamp;

@Data
public class ShiftChangeRequestDTO {
    private Long id;
    private Long userId;
    private String userName;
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
    private String approverName;
    private String rejectionReason;
    private Timestamp createdAt;

    public static ShiftChangeRequestDTO fromEntity(ShiftChangeRequest entity) {
        ShiftChangeRequestDTO dto = new ShiftChangeRequestDTO();
        dto.setId(entity.getId());
        if (entity.getUser() != null) {
            dto.setUserId(entity.getUser().getId());
            dto.setUserName(entity.getUser().getFullName());
            dto.setEmployeeCode(entity.getUser().getEmployeeCode());
            dto.setDepartment(entity.getUser().getDepartment());
        }
        dto.setTargetDate(entity.getTargetDate());
        if (entity.getCurrentShift() != null) {
            dto.setCurrentShiftId(entity.getCurrentShift().getId());
            dto.setCurrentShiftName(entity.getCurrentShift().getShiftName());
        } else {
            dto.setCurrentShiftName("Mặc định");
        }
        if (entity.getRequestedShift() != null) {
            dto.setRequestedShiftId(entity.getRequestedShift().getId());
            dto.setRequestedShiftName(entity.getRequestedShift().getShiftName());
            String start = entity.getRequestedShift().getStartTime() != null ? entity.getRequestedShift().getStartTime().toString().substring(0, 5) : "";
            String end = entity.getRequestedShift().getEndTime() != null ? entity.getRequestedShift().getEndTime().toString().substring(0, 5) : "";
            dto.setRequestedShiftTime(start + " - " + end);
        }
        dto.setReason(entity.getReason());
        dto.setStatus(entity.getStatus());
        if (entity.getApprover() != null) {
            dto.setApproverName(entity.getApprover().getFullName());
        }
        dto.setRejectionReason(entity.getRejectionReason());
        dto.setCreatedAt(entity.getCreatedAt());
        return dto;
    }
}
