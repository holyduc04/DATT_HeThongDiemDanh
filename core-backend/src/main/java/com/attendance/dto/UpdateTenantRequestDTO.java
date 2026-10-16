package com.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateTenantRequestDTO {
    @NotBlank(message = "Tên doanh nghiệp không được để trống")
    private String tenantName;
}
