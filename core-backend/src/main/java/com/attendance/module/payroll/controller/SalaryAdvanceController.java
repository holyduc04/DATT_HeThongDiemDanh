package com.attendance.module.payroll.controller;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;

import com.attendance.module.payroll.model.SalaryAdvance;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.RequestCancellationReason;
import com.attendance.module.payroll.dto.SalaryAdvanceRequestDTO;
import com.attendance.module.payroll.dto.SalaryAdvanceResponseDTO;
import com.attendance.module.payroll.dto.RejectSalaryAdvanceRequest;
import com.attendance.module.payroll.dto.SalaryAdvancePolicyRequest;
import com.attendance.module.payroll.dto.SalaryAdvancePolicyResponse;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.engine.meta.ChatbotCapable;
import com.attendance.module.payroll.service.SalaryAdvanceService;
import com.attendance.module.payroll.service.SalaryAdvancePolicyService;
import com.attendance.module.auth.service.DataScopeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/salary-advances")
@RequiredArgsConstructor
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
public class SalaryAdvanceController {

    private final SalaryAdvanceService salaryAdvanceService;
    private final SalaryAdvancePolicyService salaryAdvancePolicyService;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    @GetMapping("/policies/current")
    @PreAuthorize("hasAnyAuthority('salary-advance:submit_own', 'salary-advance:read_own', 'policy:read', 'salary-advance:read', "
            + "'salary-advance:approve', 'salary-advance:create_for_employee', 'salary-advance:policy_manage')")
    public ResponseEntity<ApiResponse<SalaryAdvancePolicyResponse>> currentPolicy(
            @RequestParam Integer month, @RequestParam Integer year) {
        return ResponseEntity.ok(ApiResponse.success(salaryAdvancePolicyService.resolve(month, year)));
    }

    @GetMapping("/policies")
    @PreAuthorize("hasAnyAuthority('salary-advance:policy_manage', 'payroll:adjustment_create', 'payroll:read_all')")
    public ResponseEntity<ApiResponse<List<SalaryAdvancePolicyResponse>>> policies() {
        return ResponseEntity.ok(ApiResponse.success(salaryAdvancePolicyService.list()));
    }

    @PostMapping("/policies")
    @PreAuthorize("hasAuthority('salary-advance:policy_manage')")
    public ResponseEntity<ApiResponse<SalaryAdvancePolicyResponse>> createPolicy(
            @Valid @RequestBody SalaryAdvancePolicyRequest request) {
        User actor = authenticatedUserService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(salaryAdvancePolicyService.create(request, actor.getId())));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('salary-advance:read', 'salary-advance:approve', "
            + "'salary-advance:create_for_employee', 'disbursement:create')")
    public ResponseEntity<ApiResponse<List<SalaryAdvanceResponseDTO>>> getAdvances(
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year
    ) {
        User currentUser = authenticatedUserService.getCurrentUser();
        int targetMonth = month != null ? month : LocalDate.now().getMonthValue();
        int targetYear = year != null ? year : LocalDate.now().getYear();

        java.util.Set<Long> visible = new java.util.LinkedHashSet<>();
        visible.addAll(dataScopeService.visibleUserIds("salary-advance:read"));
        visible.addAll(dataScopeService.visibleUserIds("salary-advance:approve"));
        visible.addAll(dataScopeService.visibleUserIds("salary-advance:create_for_employee"));
        visible.addAll(dataScopeService.visibleUserIds("disbursement:create"));
        List<SalaryAdvanceResponseDTO> data = salaryAdvanceService.getAdvancesByMonthAndYear(
                1L, targetMonth, targetYear, visible);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tạm ứng lương thành công!", data));
    }

    @GetMapping("/my")
    @PreAuthorize("hasAnyAuthority('salary-advance:submit_own', 'salary-advance:read_own')")
    public ResponseEntity<ApiResponse<List<SalaryAdvanceResponseDTO>>> getMyAdvances() {
        User currentUser = authenticatedUserService.getCurrentUser();
        List<SalaryAdvanceResponseDTO> data = salaryAdvanceService.getMyAdvances(
                1L,
                currentUser.getId()
        );
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tạm ứng cá nhân thành công!", data));
    }

    @ChatbotCapable(
            operationId = "create_salary_advance",
            title = "Đơn đề nghị tạm ứng lương",
            description = "Gửi đề nghị tạm ứng lương trong kỳ kèm số tiền (amount) và lý do cụ thể (reason).",
            permission = "salary-advance:submit_own"
    )
    @PostMapping
    @PreAuthorize("hasAnyAuthority('salary-advance:submit_own', 'salary-advance:create_for_employee')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> createAdvance(
            @Valid @RequestBody SalaryAdvanceRequestDTO request
    ) {
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO created = salaryAdvanceService.createAdvance(currentUser, request);
        return ResponseEntity.ok(ApiResponse.success("Tạo yêu cầu tạm ứng lương thành công!", created));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('salary-advance:approve')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> approveAdvance(@PathVariable Long id) {
        requireAdvanceScope(id);
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO approved = salaryAdvanceService.approveAdvance(id, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Phê duyệt đơn tạm ứng thành công!", approved));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('salary-advance:approve')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> rejectAdvance(
            @PathVariable Long id, @Valid @RequestBody RejectSalaryAdvanceRequest request) {
        requireAdvanceScope(id);
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO rejected = salaryAdvanceService.rejectAdvance(id, currentUser, request.reason());
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối đơn tạm ứng!", rejected));
    }

    @ChatbotCapable(
            operationId = "cancel_salary_advance",
            title = "Thu hồi đơn tạm ứng lương",
            description = "Thu hồi hoặc hủy đơn tạm ứng lương đang chờ duyệt theo mã đơn id.",
            permission = "salary-advance:submit_own"
    )
    @PutMapping("/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('salary-advance:submit_own', 'salary-advance:create_for_employee')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> cancelAdvance(
            @PathVariable Long id,
            @RequestBody(required = false) RequestCancellationReason body) {
        User currentUser = authenticatedUserService.getCurrentUser();
        String reason = body != null ? body.normalizedReason() : null;
        SalaryAdvanceResponseDTO cancelled = salaryAdvanceService.cancelAdvance(id, currentUser, reason);
        return ResponseEntity.ok(ApiResponse.success("Đã thu hồi yêu cầu tạm ứng lương!", cancelled));
    }

    @PostMapping("/{id}/disburse")
    @PreAuthorize("hasAuthority('disbursement:create')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> recordDisbursement(
            @PathVariable Long id, @RequestBody java.util.Map<String, String> body) {
        Long targetId = salaryAdvanceService.getUserId(id);
        if (!dataScopeService.canAccessUser(targetId, "disbursement:create")) {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, "Không có quyền chi tạm ứng của nhân viên này");
        }
        SalaryAdvanceResponseDTO result = salaryAdvanceService.recordDisbursement(id,
                authenticatedUserService.getCurrentUser(), body.get("reference"), body.get("evidence"));
        return ResponseEntity.ok(ApiResponse.success("Đã lập yêu cầu chi tạm ứng, đang chờ kết quả ngân hàng", result));
    }

    @PostMapping("/{id}/bank-result")
    @PreAuthorize("hasAuthority('payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> receiveSignedBankResult(
            @PathVariable Long id, @Valid @RequestBody SignedBankDisbursementResultRequest request) {
        Long targetId = salaryAdvanceService.getUserId(id);
        if (!dataScopeService.canAccessUser(targetId, "payroll:reconcile_paid")) {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, "Không có quyền đối soát tạm ứng của nhân viên này");
        }
        SalaryAdvanceResponseDTO result = salaryAdvanceService.applySignedBankResult(id, request,
                authenticatedUserService.getCurrentUser());
        return ResponseEntity.ok(ApiResponse.success("Đã xác minh và ghi nhận kết quả ngân hàng", result));
    }

    private void requireAdvanceScope(Long advanceId) {
        Long targetId = salaryAdvanceService.getUserId(advanceId);
        if (!dataScopeService.canAccessUser(targetId, "salary-advance:approve")) {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, "Không có quyền duyệt tạm ứng của nhân viên này");
        }
    }
}
