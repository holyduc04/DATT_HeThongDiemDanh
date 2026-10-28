package com.attendance.module.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RequestRejectionReason(
        @NotBlank(message = "Cần nêu lý do từ chối")
        @Size(max = 500, message = "Lý do từ chối không được vượt quá 500 ký tự")
        String reason) {

    public String trimmedReason() {
        return reason.trim();
    }
}
