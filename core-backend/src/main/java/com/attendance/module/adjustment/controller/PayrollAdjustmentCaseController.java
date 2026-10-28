package com.attendance.module.adjustment.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentLeaveCandidateResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentComparisonRevisionResponse;
import com.attendance.module.adjustment.dto.PayrollAdjustmentSalaryAdvanceCandidateResponse;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.adjustment.service.PayrollAdjustmentCaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll/adjustments")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class PayrollAdjustmentCaseController {
    private final PayrollAdjustmentCaseService service;
    private final AuthenticatedUserService authenticatedUserService;

    @PostMapping
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentCaseResponse>> create(
            @RequestBody PayrollAdjustmentCaseRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.create(
                request, authenticatedUserService.getCurrentUser())));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('payroll:adjustment_create','payroll:hr_confirm','payroll:approve',"
            + "'disbursement:create','disbursement:sign_approve','payroll:export_unc','payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<List<PayrollAdjustmentCaseResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success(service.list()));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('payroll:adjustment_create','payroll:hr_confirm','payroll:approve',"
            + "'disbursement:create','disbursement:sign_approve','payroll:export_unc','payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PayrollAdjustmentCaseResponse>> get(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.get(id)));
    }

    @GetMapping("/candidates/leaves")
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<List<PayrollAdjustmentLeaveCandidateResponse>>> leaveCandidates(
            @RequestParam Long userId, @RequestParam Integer month, @RequestParam Integer year) {
        return ResponseEntity.ok(ApiResponse.success(service.leaveCandidates(userId, month, year)));
    }

    @GetMapping("/candidates/salary-advances")
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<List<PayrollAdjustmentSalaryAdvanceCandidateResponse>>> salaryAdvanceCandidates(
            @RequestParam Long userId, @RequestParam Integer month, @RequestParam Integer year) {
        return ResponseEntity.ok(ApiResponse.success(service.salaryAdvanceCandidates(userId, month, year)));
    }

    @GetMapping("/{id}/comparison-revisions")
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<List<PayrollAdjustmentComparisonRevisionResponse>>> comparisonRevisions(
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.comparisonRevisions(id)));
    }
}
