package com.attendance.module.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Thông tin cặp khóa PKI và Public Key của doanh nghiệp")
public class DigitalSignatureKeyResponseDTO {

    @Schema(description = "Nhà cung cấp dịch vụ ngân hàng", example = "VIETINBANK")
    private String bankProvider;

    @Schema(description = "Số tài khoản doanh nghiệp", example = "112000123456")
    private String corporateAccountNo;

    @Schema(description = "Tên chủ tài khoản doanh nghiệp", example = "CONG TY TNHH CONG NGHE ATTENDANCE")
    private String corporateAccountName;

    @Schema(description = "Khóa công khai định dạng RSA X.509 PEM")
    private String publicKeyPem;

    @Schema(description = "Thời điểm cập nhật")
    private LocalDateTime updatedAt;

    @Schema(description = "Thông báo trạng thái")
    private String message;
}
