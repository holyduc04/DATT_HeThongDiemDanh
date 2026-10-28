package com.attendance.module.payroll.dto;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;

import com.attendance.module.payroll.model.SalaryAdvance;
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
    private Long submittedPolicyId;
    private Long approvedPolicyId;
    private String status;
    private String reason;
    private String rejectionReason;
    private Long approvedBy;
    private String approvedByName;
    private Timestamp approvedAt;
    private String disbursementStatus;
    private String disbursementReference;
    private String disbursementEvidence;
    private String bankProvider;
    private String bankEventId;
    private String bankTransactionId;
    private String bankEvidenceReference;
    private Timestamp bankVerifiedAt;
    private String disbursementFailureReason;
    private Long disbursedBy;
    private Timestamp disbursedAt;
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
                .submittedPolicyId(entity.getSubmittedPolicyId())
                .approvedPolicyId(entity.getApprovedPolicyId())
                .status(entity.getStatus().value())
                .reason(entity.getReason())
                .rejectionReason(entity.getRejectionReason())
                .approvedBy(entity.getApprovedBy())
                .approvedByName(approvedByName)
                .approvedAt(entity.getApprovedAt())
                .disbursementStatus(entity.getDisbursementStatus())
                .disbursementReference(entity.getDisbursementReference())
                .disbursementEvidence(entity.getDisbursementEvidence())
                .bankProvider(entity.getBankProvider())
                .bankEventId(entity.getBankEventId())
                .bankTransactionId(entity.getBankTransactionId())
                .bankEvidenceReference(entity.getBankEvidenceReference())
                .bankVerifiedAt(entity.getBankVerifiedAt())
                .disbursementFailureReason(entity.getDisbursementFailureReason())
                .disbursedBy(entity.getDisbursedBy())
                .disbursedAt(entity.getDisbursedAt())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
