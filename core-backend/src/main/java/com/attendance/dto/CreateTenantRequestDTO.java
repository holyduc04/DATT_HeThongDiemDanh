package com.attendance.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateTenantRequestDTO {

    @NotBlank(message = "Mã doanh nghiệp không được để trống")
    @Size(min = 2, max = 50, message = "Mã doanh nghiệp phải từ 2 đến 50 ký tự")
    private String tenantCode;

    @NotBlank(message = "Tên doanh nghiệp không được để trống")
    @Size(min = 2, max = 255, message = "Tên doanh nghiệp phải từ 2 đến 255 ký tự")
    private String tenantName;

    @NotBlank(message = "Email quản trị viên không được để trống")
    @Email(message = "Email không đúng định dạng")
    private String adminEmail;

    @NotBlank(message = "Họ và tên quản trị viên không được để trống")
    private String adminFullName;

    private String adminPassword;
}
