package com.attendance.dto;

import com.attendance.model.SalaryAdvance;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.sql.Timestamp;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAdvanceResponseDTO {

    private Long id;
    private Long userId;
    private String fullName;
    private String employeeCode;
    private String department;
    private Integer month;
    private Integer year;
    private Long amount;
    private String status;
    private String reason;
    private Long approvedBy;
    private String approvedByName;
    private Timestamp approvedAt;
    private Timestamp createdAt;

    public static SalaryAdvanceResponseDTO fromEntity(SalaryAdvance entity, String approvedByName) {
        if (entity == null) return null;
        return SalaryAdvanceResponseDTO.builder()
                .id(entity.getId())
                .userId(entity.getUser() != null ? entity.getUser().getId() : null)
                .fullName(entity.getUser() != null ? entity.getUser().getFullName() : null)
                .employeeCode(entity.getUser() != null ? entity.getUser().getEmployeeCode() : null)
                .department(entity.getUser() != null ? entity.getUser().getDepartment() : null)
                .month(entity.getMonth())
                .year(entity.getYear())
                .amount(entity.getAmount())
                .status(entity.getStatus().value())
                .reason(entity.getReason())
                .approvedBy(entity.getApprovedBy())
                .approvedByName(approvedByName)
                .approvedAt(entity.getApprovedAt())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
