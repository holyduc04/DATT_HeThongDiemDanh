package com.attendance.module.adjustment.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCalculateRequest;
import com.attendance.module.adjustment.dto.PayrollAdjustmentRejectRequest;
import com.attendance.module.adjustment.dto.PayrollAdjustmentRunResponse;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.adjustment.service.PayrollAdjustmentRunService;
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
@RequestMapping("/api/v1/payroll/adjustments")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class PayrollAdjustmentRunController {
    private final PayrollAdjustmentRunService service;
    private final AuthenticatedUserService users;

    @PostMapping("/{caseId}/calculate")
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentRunResponse>> calculate(
            @PathVariable Long caseId, @RequestBody PayrollAdjustmentCalculateRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.calculate(caseId,
                request == null ? null : request.comparisonRevisionId(), users.getCurrentUser())));
    }

    @GetMapping("/{caseId}/runs")
    @PreAuthorize("hasAnyAuthority('payroll:adjustment_create','payroll:hr_confirm','payroll:approve',"
            + "'disbursement:create','disbursement:sign_approve','payroll:export_unc','payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<List<PayrollAdjustmentRunResponse>>> list(@PathVariable Long caseId) {
        return ResponseEntity.ok(ApiResponse.success(service.list(caseId)));
    }

    @GetMapping("/runs/{id}")
    @PreAuthorize("hasAnyAuthority('payroll:adjustment_create','payroll:hr_confirm','payroll:approve',"
            + "'disbursement:create','disbursement:sign_approve','payroll:export_unc','payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentRunResponse>> get(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.get(id)));
    }

    @PostMapping("/runs/{id}/hr-confirm")
    @PreAuthorize("hasAuthority('payroll:hr_confirm')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentRunResponse>> confirm(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.confirm(id, users.getCurrentUser())));
    }

    @PostMapping("/runs/{id}/approve")
    @PreAuthorize("hasAuthority('payroll:approve')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentRunResponse>> approve(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.approve(id, users.getCurrentUser())));
    }

    @PostMapping("/runs/{id}/hr-reject")
    @PreAuthorize("hasAuthority('payroll:hr_confirm')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentRunResponse>> hrReject(
            @PathVariable Long id, @RequestBody PayrollAdjustmentRejectRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.reject(id,
                request == null ? null : request.reason(), users.getCurrentUser(), false)));
    }

    @PostMapping("/runs/{id}/director-reject")
    @PreAuthorize("hasAuthority('payroll:approve')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentRunResponse>> directorReject(
            @PathVariable Long id, @RequestBody PayrollAdjustmentRejectRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.reject(id,
                request == null ? null : request.reason(), users.getCurrentUser(), true)));
    }
}
