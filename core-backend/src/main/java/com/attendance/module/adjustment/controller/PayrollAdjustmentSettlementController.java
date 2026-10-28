package com.attendance.module.adjustment.controller;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentSettlementResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentRecoveryEvidenceRequest;
import com.attendance.module.adjustment.dto.PayrollAdjustmentRecoveryEvidenceDecisionRequest;
import com.attendance.module.adjustment.dto.PayrollAdjustmentRecoveryEvidenceResponse;
import com.attendance.module.payroll.dto.RetryDisbursementRequest;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.adjustment.service.PayrollAdjustmentSettlementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll/adjustment-settlements")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class PayrollAdjustmentSettlementController {
    private final PayrollAdjustmentSettlementService settlements;
    private final AuthenticatedUserService authenticatedUsers;
    private final DataScopeService scope;

    @GetMapping("/{runId}")
    @PreAuthorize("hasAnyAuthority('payroll:read_all','disbursement:create','disbursement:sign_approve','payroll:export_unc','payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> get(@PathVariable long runId) {
        for (String permission : new String[]{"payroll:read_all", "disbursement:create",
                "disbursement:sign_approve", "payroll:export_unc", "payroll:reconcile_paid"}) {
            try {
                return ResponseEntity.ok(ApiResponse.success(settlements.get(runId, permission)));
            } catch (com.attendance.exception.AppException exception) {
                if (exception.getErrorCode() != com.attendance.enums.ErrorCode.AUTH_FORBIDDEN) throw exception;
            }
        }
        throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.AUTH_FORBIDDEN,
                "Không có quyền xem nghĩa vụ điều chỉnh này");
    }

    @PostMapping("/{runId}/obligation")
    @PreAuthorize("hasAuthority('disbursement:create')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> create(@PathVariable long runId) {
        return ResponseEntity.ok(ApiResponse.success(settlements.create(runId, authenticatedUsers.getCurrentUser())));
    }

    @PostMapping("/{runId}/sign")
    @PreAuthorize("hasAuthority('disbursement:sign_approve')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> sign(@PathVariable long runId) {
        return ResponseEntity.ok(ApiResponse.success(settlements.sign(runId, scope.currentTenantId(),
                authenticatedUsers.getCurrentUser())));
    }

    @PostMapping("/{runId}/export-unc")
    @PreAuthorize("hasAuthority('payroll:export_unc')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> export(@PathVariable long runId) {
        return ResponseEntity.ok(ApiResponse.success("Đã ghi nhận lệnh chờ đối soát ngân hàng; chưa tự động gửi ngân hàng",
                settlements.export(runId, scope.currentTenantId(), authenticatedUsers.getCurrentUser())));
    }

    @PostMapping("/{runId}/bank-result")
    @PreAuthorize("hasAuthority('payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> bankResult(
            @PathVariable long runId, @Valid @RequestBody SignedBankDisbursementResultRequest request) {
        return ResponseEntity.ok(ApiResponse.success(settlements.applyBankResult(runId, scope.currentTenantId(),
                request, authenticatedUsers.getCurrentUser())));
    }

    @PostMapping("/{runId}/retry")
    @PreAuthorize("hasAuthority('disbursement:create')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> retry(
            @PathVariable long runId, @Valid @RequestBody RetryDisbursementRequest request) {
        return ResponseEntity.ok(ApiResponse.success(settlements.retry(runId, request.reason(),
                authenticatedUsers.getCurrentUser())));
    }

    @PostMapping("/{runId}/recovery-evidence")
    @PreAuthorize("hasAuthority('payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> reportRecoveryEvidence(
            @PathVariable long runId, @Valid @RequestBody PayrollAdjustmentRecoveryEvidenceRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Đã ghi chứng từ chờ xác minh; công nợ chưa được thu hồi",
                settlements.reportRecoveryEvidence(runId, request, authenticatedUsers.getCurrentUser())));
    }

    @GetMapping("/{runId}/recovery-evidence")
    @PreAuthorize("hasAnyAuthority('payroll:read_all','payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<List<PayrollAdjustmentRecoveryEvidenceResponse>>> recoveryEvidence(
            @PathVariable long runId) {
        try {
            return ResponseEntity.ok(ApiResponse.success(settlements.recoveryEvidence(runId, "payroll:read_all")));
        } catch (com.attendance.exception.AppException exception) {
            if (exception.getErrorCode() != com.attendance.enums.ErrorCode.AUTH_FORBIDDEN) throw exception;
            return ResponseEntity.ok(ApiResponse.success(settlements.recoveryEvidence(runId, "payroll:reconcile_paid")));
        }
    }

    @PostMapping("/{runId}/recovery-evidence/{evidenceId}/verify")
    @PreAuthorize("hasAuthority('payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> verifyRecoveryEvidence(
            @PathVariable long runId, @PathVariable long evidenceId,
            @Valid @RequestBody PayrollAdjustmentRecoveryEvidenceDecisionRequest request) {
        return ResponseEntity.ok(ApiResponse.success(settlements.verifyRecoveryEvidence(runId, evidenceId,
                request.note(), authenticatedUsers.getCurrentUser())));
    }

    @PostMapping("/{runId}/recovery-evidence/{evidenceId}/reject")
    @PreAuthorize("hasAuthority('payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentSettlementResponse>> rejectRecoveryEvidence(
            @PathVariable long runId, @PathVariable long evidenceId,
            @Valid @RequestBody PayrollAdjustmentRecoveryEvidenceDecisionRequest request) {
        return ResponseEntity.ok(ApiResponse.success(settlements.rejectRecoveryEvidence(runId, evidenceId,
                request.note(), authenticatedUsers.getCurrentUser())));
    }
}
