package com.attendance.module.attendance.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Giải trình giờ vào/ra của bản chấm công thuộc người đang đăng nhập")
public record SubmitAttendanceCorrectionRequest(
        @Schema(description = "ID bản chấm công cần giải trình", requiredMode = Schema.RequiredMode.REQUIRED)
        Long attendanceId,
        @Schema(description = "Giờ vào đề nghị, dạng yyyy-MM-dd HH:mm:ss; bỏ qua để giữ giờ hiện tại",
                example = "2026-10-27 08:00:00")
        String requestedCheckIn,
        @Schema(description = "Giờ ra đề nghị, dạng yyyy-MM-dd HH:mm:ss; bỏ qua để giữ giờ hiện tại",
                example = "2026-10-27 17:00:00")
        String requestedCheckOut,
        @Schema(description = "Lý do giải trình", requiredMode = Schema.RequiredMode.REQUIRED)
        String reason,
        @Schema(description = "ID hồ sơ nộp muộn đã được mở cho kỳ lương đã chi")
        Long lateIntakeId) { }
