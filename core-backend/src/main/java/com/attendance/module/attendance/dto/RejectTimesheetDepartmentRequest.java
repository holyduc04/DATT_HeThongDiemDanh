package com.attendance.module.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectTimesheetDepartmentRequest(
        @NotBlank(message = "Cần nhập lý do trả bảng công")
        @Size(max = 500, message = "Lý do trả bảng công tối đa 500 ký tự")
        String note) {
}
