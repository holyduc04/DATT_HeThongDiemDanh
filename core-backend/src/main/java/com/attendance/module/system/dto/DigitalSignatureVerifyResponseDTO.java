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
@Schema(description = "Kết quả xác thực tính toàn vẹn và chữ ký số")
public class DigitalSignatureVerifyResponseDTO {

    @Schema(description = "Kết quả xác thực (true: hợp lệ không bị giả mạo, false: chữ ký không khớp hoặc dữ liệu bị sửa đổi)", example = "true")
    private boolean valid;

    @Schema(description = "Mã lệnh chi lương")
    private String orderCode;

    @Schema(description = "Mã băm SHA-256 đối chiếu")
    private String payloadHash;

    @Schema(description = "Thông điệp diễn giải chi tiết")
    private String message;
}
