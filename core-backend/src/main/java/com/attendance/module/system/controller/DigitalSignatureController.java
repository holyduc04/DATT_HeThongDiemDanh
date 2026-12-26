package com.attendance.module.system.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.DigitalSignatureKeyResponseDTO;
import com.attendance.module.system.dto.DigitalSignatureSignRequestDTO;
import com.attendance.module.system.dto.DigitalSignatureVerifyRequestDTO;
import com.attendance.module.system.dto.DigitalSignatureVerifyResponseDTO;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.payroll.dto.DisbursementOrderResponseDTO;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.system.service.DigitalSignatureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/digital-signature")
@RequiredArgsConstructor
@Tag(name = "Digital Signature & Bank Disbursement", description = "Quản lý Chữ ký số PKI RSA-2048 & Lệnh chi lương Ngân hàng")
public class DigitalSignatureController {

    private final DigitalSignatureService digitalSignatureService;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    @PostMapping("/generate-keys")
    @PreAuthorize("hasAuthority('bank:config')")
    @Operation(summary = "Khởi tạo cặp khóa PKI RSA-2048 cho doanh nghiệp", description = "Tạo khóa bí mật (mã hóa AES-256) và khóa công khai PEM cho doanh nghiệp.")
    public ApiResponse<DigitalSignatureKeyResponseDTO> generateKeys(
            @RequestParam(required = false, defaultValue = "VIETINBANK") String bankProvider) {

        Long tenantId = dataScopeService.currentTenantId();
        DigitalSignatureKeyResponseDTO response = digitalSignatureService.generateAndSaveTenantKeyPair(tenantId, bankProvider);
        return ApiResponse.success("Đã khởi tạo và cập nhật cặp khóa ký số thành công!", response);
    }

    @GetMapping("/public-key")
    @PreAuthorize("hasAnyAuthority('bank:config', 'payroll:sign_lock', 'payroll:read_all', 'payroll:export_unc')")
    @Operation(summary = "Lấy Public Key PEM của doanh nghiệp", description = "Tải về Khóa công khai chuẩn X.509 PEM dùng để chia sẻ cho Ngân hàng hoặc bên thứ ba xác thực.")
    public ApiResponse<DigitalSignatureKeyResponseDTO> getPublicKey() {
        Long tenantId = dataScopeService.currentTenantId();
        DigitalSignatureKeyResponseDTO response = digitalSignatureService.getTenantPublicKey(tenantId);
        return ApiResponse.success(response);
    }

    @PostMapping("/sign-payroll")
    @PreAuthorize("hasAuthority('payroll:sign_lock')")
    @Operation(summary = "Ký số Lệnh chi lương", description = "Chủ doanh nghiệp ký số bảng lương đã LOCKED bằng khóa bí mật RSA 2048-bit, tạo lệnh chi niêm phong bất biến.")
    public ApiResponse<DisbursementOrderResponseDTO> signPayroll(
            @Valid @RequestBody DigitalSignatureSignRequestDTO request) {

        Long tenantId = dataScopeService.currentTenantId();
        User currentUser = authenticatedUserService.getCurrentUser();

        DisbursementOrderResponseDTO response = digitalSignatureService.signPayrollPeriod(
                request.getPeriodId(), request.getMonth(), request.getYear(), tenantId, currentUser);

        return ApiResponse.success("Ký số và phát hành Lệnh chi lương thành công!", response);
    }

    @GetMapping("/payroll-order")
    @PreAuthorize("hasAnyAuthority('payroll:sign_lock', 'payroll:read_all', 'payroll:export_unc')")
    @Operation(summary = "Lấy thông tin Lệnh chi và Chữ ký số", description = "Truy vấn trạng thái, băm dữ liệu và chữ ký số điện tử của một kỳ lương.")
    public ApiResponse<DisbursementOrderResponseDTO> getPayrollOrder(
            @RequestParam(required = false) Long periodId,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year) {
        Long tenantId = dataScopeService.currentTenantId();
        DisbursementOrderResponseDTO response;
        if (periodId != null) {
            response = digitalSignatureService.getDisbursementOrderByPeriod(periodId, tenantId);
        } else if (month != null && year != null) {
            response = digitalSignatureService.getDisbursementOrderByMonthAndYear(month, year, tenantId);
        } else {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.INVALID_REQUEST,
                    "Cần cung cấp periodId hoặc cả month và year");
        }
        return ApiResponse.success(response);
    }

    @PostMapping("/verify")
    @PreAuthorize("hasAnyAuthority('payroll:sign_lock', 'payroll:read_all', 'payroll:export_unc')")
    @Operation(summary = "Xác thực tính hợp lệ của Chữ ký số", description = "Kiểm tra tính toàn vẹn (Anti-tampering) và chữ ký số SHA256withRSA của bảng lương.")
    public ApiResponse<DigitalSignatureVerifyResponseDTO> verifySignature(
            @RequestBody DigitalSignatureVerifyRequestDTO request) {

        Long tenantId = dataScopeService.currentTenantId();
        DigitalSignatureVerifyResponseDTO response = digitalSignatureService.verifyPayrollSignature(request, tenantId);
        return ApiResponse.success(response);
    }
}
