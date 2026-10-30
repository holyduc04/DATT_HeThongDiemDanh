package com.attendance.module.auth.dto;

import com.attendance.enums.AccountStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepartmentRequestDTO {

    @NotBlank(message = "Mã phòng ban không được để trống")
    @Size(max = 50, message = "Mã phòng ban tối đa 50 ký tự")
    private String departmentCode;

    @NotBlank(message = "Tên phòng ban không được để trống")
    @Size(max = 255, message = "Tên phòng ban tối đa 255 ký tự")
    private String departmentName;

    @Size(max = 50, message = "Miền nhiệm vụ tối đa 50 ký tự")
    private String domain;

    @Size(max = 500, message = "Mô tả tối đa 500 ký tự")
    private String description;

    private Long branchId;

    private Long managerId;

    private Long parentId;

    @Builder.Default
    private String status = com.attendance.enums.AccountStatus.ACTIVE.value();
}
