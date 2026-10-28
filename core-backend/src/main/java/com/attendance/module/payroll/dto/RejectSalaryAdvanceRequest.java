package com.attendance.module.payroll.dto;

import com.attendance.module.payroll.model.SalaryAdvance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectSalaryAdvanceRequest(
        @NotBlank(message = "Cần nhập lý do từ chối tạm ứng")
        @Size(max = 500, message = "Lý do từ chối tối đa 500 ký tự")
        String reason) {
}
