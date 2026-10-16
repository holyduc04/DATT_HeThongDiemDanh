package com.attendance.dto;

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
@Schema(description = "Chi tiết Lệnh chi lương và Chữ ký số điện tử")
public class DisbursementOrderResponseDTO {

    @Schema(description = "ID bản ghi lệnh chi")
    private Long id;

    @Schema(description = "ID tổ chức (Tenant)")
    private Long tenantId;

    @Schema(description = "ID kỳ lương")
    private Long periodId;

    @Schema(description = "Tháng của kỳ lương")
    private Integer month;

    @Schema(description = "Năm của kỳ lương")
    private Integer year;

    @Schema(description = "Mã định danh lệnh chi ngân hàng", example = "DSB-1-10-2026-1728472938")
    private String orderCode;

    @Schema(description = "Ngân hàng thực hiện", example = "VIETINBANK")
    private String bankProvider;

    @Schema(description = "Tổng số tiền chi lương (VNĐ)", example = "250000000")
    private Long totalAmount;

    @Schema(description = "Tổng số người thụ hưởng", example = "25")
    private Integer totalRecipients;

    @Schema(description = "Băm mật mã SHA-256 của bảng dữ liệu chi lương", example = "a1b2c3d4...")
    private String payloadHash;

    @Schema(description = "Chữ ký số điện tử RSA-SHA256 Base64")
    private String signature;

    @Schema(description = "ID người thực hiện ký số")
    private Long signedByUserId;

    @Schema(description = "Họ tên người ký số")
    private String signedByName;

    @Schema(description = "Thời điểm ký số")
    private LocalDateTime signedAt;

    @Schema(description = "Mã giao dịch từ phía ngân hàng (FT Code)")
    private String bankTransactionId;

    @Schema(description = "Trạng thái lệnh chi", example = "SIGNED")
    private String status;

    @Schema(description = "Chi tiết lỗi (nếu có)")
    private String errorDetails;
}
