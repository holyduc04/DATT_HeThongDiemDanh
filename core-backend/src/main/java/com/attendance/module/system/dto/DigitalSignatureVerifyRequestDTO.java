package com.attendance.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Yêu cầu kiểm tra xác thực tính hợp lệ của chữ ký số")
public class DigitalSignatureVerifyRequestDTO {

    @Schema(description = "ID kỳ lương để tự động kiểm tra đối chiếu dữ liệu lưu trong hệ thống", example = "1")
    private Long periodId;

    @Schema(description = "Tháng của kỳ lương (tùy chọn thay thế cho periodId)", example = "10")
    private Integer month;

    @Schema(description = "Năm của kỳ lương (tùy chọn thay thế cho periodId)", example = "2026")
    private Integer year;

    @Schema(description = "Nội dung Canonical Payload nếu kiểm tra trực tiếp (tùy chọn)")
    private String payload;

    @Schema(description = "Chữ ký Base64 cần xác thực nếu kiểm tra trực tiếp (tùy chọn)")
    private String signature;

    @Schema(description = "Khóa công khai X.509 PEM cần đối chiếu nếu kiểm tra độc lập ngoài hệ thống (tùy chọn)")
    private String publicKeyPem;
}
