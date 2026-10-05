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

    // --- HÀM MAPPER: CHUYỂN TỪ ENTITY SANG DTO SỬ DỤNG BUILDER ---
    public static UserResponseDTO fromEntity(User user) {
        if (user == null) {
            return null;
        }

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
                .status(user.getStatus())
                .employeeCode(user.getEmployeeCode())
                .baseSalary(user.getBaseSalary())
                .shiftId(user.getShift() != null ? user.getShift().getId() : null)
                .shiftName(user.getShift() != null ? user.getShift().getShiftName() : null)
                .branchId(user.getBranch() != null ? user.getBranch().getId() : null)
                .branchName(user.getBranch() != null ? user.getBranch().getBranchName() : null)
                .branchCode(user.getBranch() != null ? user.getBranch().getBranchCode() : null)
                .build();
    }
}