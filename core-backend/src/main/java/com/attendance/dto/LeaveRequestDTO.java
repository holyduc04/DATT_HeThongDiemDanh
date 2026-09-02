package com.attendance.dto;

import com.attendance.model.LeaveRequest;
import lombok.Data;
import java.sql.Date;
import java.sql.Timestamp;

@Data
public class LeaveRequestDTO {
    private Long id;
    private Long userId;
    private String userName;
    private String department;
    private String type;
    private Date startDate;
    private Date endDate;
    private String reason;
    private String status;
    private Timestamp createdAt;
    private String attachmentPath;
    private String employeeCode;

    // Hàm chuyển đổi từ Entity sang DTO
    public static LeaveRequestDTO fromEntity(LeaveRequest entity) {
        LeaveRequestDTO dto = new LeaveRequestDTO();
        dto.setId(entity.getId());
        dto.setUserId(entity.getUser().getId());
        dto.setUserName(entity.getUser().getFullName());
        dto.setDepartment(entity.getUser().getDepartment());
        dto.setType(entity.getType());
        dto.setStartDate(entity.getStartDate());
        dto.setEndDate(entity.getEndDate());
        dto.setReason(entity.getReason());
        dto.setStatus(entity.getStatus());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setAttachmentPath(entity.getAttachmentPath());
        dto.setEmployeeCode(entity.getUser().getEmployeeCode());
        return dto;
    }
}