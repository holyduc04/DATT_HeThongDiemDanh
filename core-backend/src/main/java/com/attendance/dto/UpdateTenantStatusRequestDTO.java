package com.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateTenantStatusRequestDTO {
    @NotBlank(message = "Trạng thái không được để trống")
    private String status;
}
