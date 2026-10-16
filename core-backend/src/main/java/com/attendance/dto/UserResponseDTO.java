package com.attendance.dto;

import com.attendance.model.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserResponseDTO {
    private Long id;
    private String fullName;
    private String email;
    private String department;
    private Long departmentId;
    private String departmentCode;
    private String role;
    private String jobTitle;
    private Long jobTitleId;
    private String avatarPath;
    private Long shiftId;
    private String shiftName;
    private Long branchId;
    private String branchName;
    private String branchCode;
    private String status;
    private String employeeCode;
    private Long baseSalary;
    private Long insuranceSalary;
    private Long responsibilityAllowance;
    private Long otherAllowance;
    private String bankAccountNumber;
    private String bankAccountName;
    private String bankName;
    private String bankBin;

    public static String maskBankAccount(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return null;
        }
        String trimmed = accountNumber.trim();
        if (trimmed.length() <= 4) {
            return "******" + trimmed;
        }
        return "******" + trimmed.substring(trimmed.length() - 4);
    }

    // --- HÀM MAPPER MẶC ĐỊNH (Tương thích ngược, tự động che mặt nạ STK) ---
    public static UserResponseDTO fromEntity(User user) {
        return fromEntity(user, true, false);
    }

    // --- HÀM MAPPER FIELD PROJECTION BẢO VỆ DỮ LIỆU NHẠY CẢM ---
    public static UserResponseDTO fromEntity(User user, boolean canViewSalary, boolean canViewFullBank) {
        if (user == null) {
            return null;
        }

        String bankAcc = canViewFullBank 
                ? user.getBankAccountNumber() 
                : maskBankAccount(user.getBankAccountNumber());

        return UserResponseDTO.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .department(user.getDepartment())
                .departmentId(user.getDepartmentEntity() != null ? user.getDepartmentEntity().getId() : null)
                .departmentCode(user.getDepartmentEntity() != null ? user.getDepartmentEntity().getDepartmentCode() : null)
                .role(user.getRole())
                .jobTitle(user.getJobTitle())
                .jobTitleId(user.getJobTitleEntity() != null ? user.getJobTitleEntity().getId() : null)
                .avatarPath(user.getAvatarPath())
                .status(user.getStatus() != null ? user.getStatus().value() : null)
                .employeeCode(user.getEmployeeCode())
                .baseSalary(canViewSalary ? user.getBaseSalary() : null)
                .insuranceSalary(canViewSalary ? user.getInsuranceSalary() : null)
                .responsibilityAllowance(canViewSalary ? user.getResponsibilityAllowance() : null)
                .otherAllowance(canViewSalary ? user.getOtherAllowance() : null)
                .bankAccountNumber(bankAcc)
                .bankAccountName(user.getBankAccountName())
                .bankName(user.getBankName())
                .bankBin(user.getBankBin())
                .shiftId(user.getShift() != null ? user.getShift().getId() : null)
                .shiftName(user.getShift() != null ? user.getShift().getShiftName() : null)
                .branchId(user.getBranch() != null ? user.getBranch().getId() : null)
                .branchName(user.getBranch() != null ? user.getBranch().getBranchName() : null)
                .branchCode(user.getBranch() != null ? user.getBranch().getBranchCode() : null)
                .build();
    }
}