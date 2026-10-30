package com.attendance.module.auth.dto;

import lombok.*;

import java.sql.Timestamp;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepartmentResponseDTO {

    private Long id;
    private String departmentCode;
    private String departmentName;
    private String domain;
    private String description;

    private Long branchId;
    private String branchCode;
    private String branchName;

    private Long managerId;
    private String managerName;
    private String managerEmail;

    private Long parentId;
    private String parentName;

    private Long memberCount;

    private String status;
    private Timestamp createdAt;
    private Timestamp updatedAt;
}
