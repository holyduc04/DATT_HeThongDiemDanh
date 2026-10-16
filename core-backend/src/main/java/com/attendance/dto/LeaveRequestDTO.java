package com.attendance.dto;

import com.attendance.model.LeaveRequest;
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

    // Hàm chuyển đổi từ Entity sang DTO sử dụng Builder
    public static LeaveRequestDTO fromEntity(LeaveRequest entity) {
        if (entity == null) {
            return null;
        }

        return LeaveRequestDTO.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getId() : null)
                .userName(entity.getUser() != null ? entity.getUser().getFullName() : null)
                .department(entity.getUser() != null ? entity.getUser().getDepartment() : null)
                .employeeCode(entity.getUser() != null ? entity.getUser().getEmployeeCode() : null)
                .type(entity.getType())
                .startDate(entity.getStartDate())
                .endDate(entity.getEndDate())
                .reason(entity.getReason())
                .status(entity.getStatus().value())
                .createdAt(entity.getCreatedAt())
                .attachmentPath(entity.getAttachmentPath())
                .build();
    }
}