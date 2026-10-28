package com.attendance.module.attendance.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Đề nghị điểm danh từ xa cho ca đã phân trong ngày hiện tại")
public record RemoteCheckInRequest(
        @Schema(description = "Ca đã phân; bỏ qua nếu chỉ có một ca phù hợp")
        Long shiftId,
        @Schema(description = "Lý do điểm danh từ xa")
        String reason) { }
