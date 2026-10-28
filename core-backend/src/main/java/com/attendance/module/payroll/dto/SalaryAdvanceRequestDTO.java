package com.attendance.module.payroll.dto;

import com.attendance.module.payroll.model.SalaryAdvance;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAdvanceRequestDTO {

    private Long userId;

    @NotNull(message = "Tháng tạm ứng không được để trống")
    @Min(value = 1, message = "Tháng phải từ 1 đến 12")
    @Max(value = 12, message = "Tháng phải từ 1 đến 12")
    private Integer month;

    @NotNull(message = "Năm tạm ứng không được để trống")
    @Min(value = 2020, message = "Năm không hợp lệ")
    private Integer year;

    @NotNull(message = "Số tiền tạm ứng không được để trống")
    @Min(value = 1, message = "Số tiền tạm ứng phải lớn hơn 0")
    private Long amount;

    private String reason;
}
