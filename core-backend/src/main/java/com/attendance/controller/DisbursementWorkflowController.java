package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.CreateDisbursementOrderRequest;
import com.attendance.dto.ReconcileDisbursementRequest;
import com.attendance.dto.RetryDisbursementRequest;
import com.attendance.model.BankDisbursementOrder;
import com.attendance.model.DisbursementItem;
import com.attendance.model.User;
import com.attendance.repository.DisbursementItemRepository;
import com.attendance.repository.BankDisbursementOrderRepository;
import com.attendance.repository.PayrollLineRepository;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.DisbursementWorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/disbursements")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class DisbursementWorkflowController {

    private final DisbursementWorkflowService disbursementWorkflowService;
    private final DisbursementItemRepository disbursementItemRepository;
    private final BankDisbursementOrderRepository orderRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    @PostMapping("/orders")
    @PreAuthorize("hasAuthority('disbursement:create')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> createOrder(@Valid @RequestBody CreateDisbursementOrderRequest payload) {
        Long tenantId = dataScopeService.currentTenantId();
        User creator = authenticatedUserService.getCurrentUser();
        Long revisionId = payload.payrollRevisionId();
        requireRevisionScope(revisionId, "disbursement:create");

        BankDisbursementOrder order = disbursementWorkflowService.createDisbursementOrder(tenantId, revisionId, creator);
        return ResponseEntity.ok(ApiResponse.success("Tạo lệnh chi lương nháp (DRAFT) thành công!", order));
    }

    @GetMapping("/orders/by-revision/{revisionId}")
    @PreAuthorize("hasAnyAuthority('payroll:read_all', 'disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> getOrderByRevision(@PathVariable Long revisionId) {
        BankDisbursementOrder order = orderRepository.findByPayrollRevisionId(revisionId)
                .orElseThrow(() -> new com.attendance.exception.AppException(
                        com.attendance.enums.ErrorCode.REQ_NOT_FOUND, "Chưa có lệnh chi cho bản lương này"));
        requireAnyRevisionScope(revisionId);
        return ResponseEntity.ok(ApiResponse.success(order));
    }

    @PostMapping("/orders/{id}/sign")
    @PreAuthorize("hasAuthority('disbursement:sign_approve')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> signOrder(@PathVariable Long id) {
        requireOrderScope(id, "disbursement:sign_approve");
        Long tenantId = dataScopeService.currentTenantId();
        User signer = authenticatedUserService.getCurrentUser();

        BankDisbursementOrder signed = disbursementWorkflowService.signDisbursementOrder(tenantId, id, signer);
        return ResponseEntity.ok(ApiResponse.success("Ký số phê duyệt lệnh chi lương thành công! Lệnh chi đã chuyển sang trạng thái SIGNED.", signed));
    }

    @PostMapping("/orders/{id}/retry")
    @PreAuthorize("hasAuthority('disbursement:create')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> retryOrder(
            @PathVariable Long id, @Valid @RequestBody RetryDisbursementRequest request) {
        requireOrderScope(id, "disbursement:create");
        User creator = authenticatedUserService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(
                disbursementWorkflowService.retryFailedOrder(id, request.reason(), creator)));
    }

    @PostMapping("/orders/{id}/export-unc")
    @PreAuthorize("hasAuthority('payroll:export_unc')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> exportUnc(@PathVariable Long id) {
        requireOrderScope(id, "payroll:export_unc");
        Long tenantId = dataScopeService.currentTenantId();
        User exporter = authenticatedUserService.getCurrentUser();

        BankDisbursementOrder exported = disbursementWorkflowService.exportUnc(tenantId, id, exporter);
        return ResponseEntity.ok(ApiResponse.success("Xuất file Ủy nhiệm chi (UNC) thành công! Đang chờ đối soát ngân hàng.", exported));
    }

    @PostMapping("/orders/{id}/reconcile")
    @PreAuthorize("hasAuthority('payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> reconcile(
            @PathVariable Long id,
            @Valid @RequestBody ReconcileDisbursementRequest payload) {
        requireOrderScope(id, "payroll:reconcile_paid");
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();

        boolean success = payload.success();
        String transactionId = payload.transactionId();

        BankDisbursementOrder reconciled = disbursementWorkflowService.reconcilePayment(tenantId, id, success, transactionId, operator);
        return ResponseEntity.ok(ApiResponse.success("Ghi nhận kết quả đối soát thành công!", reconciled));
    }

    @GetMapping("/orders/{id}/items")
    @PreAuthorize("hasAnyAuthority('payroll:read_all', 'disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<List<DisbursementItem>>> getItems(@PathVariable Long id) {
        BankDisbursementOrder order = orderRepository.findById(id)
                .orElseThrow(() -> new com.attendance.exception.AppException(
                        com.attendance.enums.ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi"));
        requireAnyRevisionScope(order.getPayrollRevisionId());
        Long tenantId = dataScopeService.currentTenantId();
        List<DisbursementItem> items = disbursementItemRepository.findByOrderId(id);
        return ResponseEntity.ok(ApiResponse.success(items));
    }

    private void requireOrderScope(Long orderId, String permission) {
        BankDisbursementOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new com.attendance.exception.AppException(
                        com.attendance.enums.ErrorCode.REQ_NOT_FOUND, "Không tìm thấy lệnh chi"));
        requireRevisionScope(order.getPayrollRevisionId(), permission);
    }

    private void requireAnyRevisionScope(Long revisionId) {
        for (String permission : List.of("payroll:read_all", "disbursement:create",
                "disbursement:sign_approve", "payroll:export_unc", "payroll:reconcile_paid")) {
            if (hasFullRevisionScope(revisionId, permission)) return;
        }
        throw new com.attendance.exception.AppException(
                com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, "Không có quyền xem toàn bộ lệnh chi này");
    }

    private void requireRevisionScope(Long revisionId, String permission) {
        if (!hasFullRevisionScope(revisionId, permission)) {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, "Không có quyền xử lý toàn bộ lệnh chi này");
        }
    }

    private boolean hasFullRevisionScope(Long revisionId, String permission) {
        if (revisionId == null) return false;
        java.util.Set<Long> visible = dataScopeService.visibleUserIds(permission);
        List<com.attendance.model.PayrollLine> lines = payrollLineRepository.findByPayrollRevisionId(revisionId);
        return !lines.isEmpty() && lines.stream().allMatch(line -> visible.contains(line.getUserId()));
    }
}
