package com.attendance.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Yêu cầu ký số bảng lương kỳ lương")
public class DigitalSignatureSignRequestDTO {

    @Schema(description = "ID của kỳ lương đã LOCKED cần ký số", example = "1")
    private Long periodId;

    @Schema(description = "Tháng của kỳ lương (tùy chọn thay thế cho periodId)", example = "10")
    private Integer month;

    @Schema(description = "Năm của kỳ lương (tùy chọn thay thế cho periodId)", example = "2026")
    private Integer year;

    @Schema(description = "Nhà cung cấp ngân hàng (mặc định lấy cấu hình mặc định của doanh nghiệp)", example = "VIETINBANK")
    private String bankProvider;
}
