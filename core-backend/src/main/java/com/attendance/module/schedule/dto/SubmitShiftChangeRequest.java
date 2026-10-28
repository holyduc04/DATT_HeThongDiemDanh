package com.attendance.module.schedule.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Đề nghị đổi ca của nhân viên; targetUserId chỉ dùng khi đổi với đồng nghiệp")
public record SubmitShiftChangeRequest(
        @Schema(description = "Nhân viên gửi đơn", requiredMode = Schema.RequiredMode.REQUIRED)
        Long userId,
        @Schema(description = "Ngày của ca cần đổi (YYYY-MM-DD)", format = "date", requiredMode = Schema.RequiredMode.REQUIRED)
        String targetDate,
        @Schema(description = "Ca muốn nhận", requiredMode = Schema.RequiredMode.REQUIRED)
        Long requestedShiftId,
        @Schema(description = "Ca hiện tại; có thể bỏ qua nếu ngày đó chỉ có một ca")
        Long currentShiftId,
        @Schema(description = "Đồng nghiệp được mời đổi ca, nếu có")
        Long targetUserId,
        @Schema(description = "Lý do do nhân viên nhập")
        String reason) { }
