package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.model.BankDisbursementOrder;
import com.attendance.model.DisbursementItem;
import com.attendance.model.User;
import com.attendance.repository.DisbursementItemRepository;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.DisbursementWorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/disbursements")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class DisbursementWorkflowController {

    private final DisbursementWorkflowService disbursementWorkflowService;
    private final DisbursementItemRepository disbursementItemRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    @PostMapping("/orders")
    @PreAuthorize("hasAuthority('disbursement:create')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> createOrder(@RequestBody Map<String, Object> payload) {
        Long tenantId = dataScopeService.currentTenantId();
        User creator = authenticatedUserService.getCurrentUser();
        Long revisionId = Long.valueOf(payload.get("payrollRevisionId").toString());

        BankDisbursementOrder order = disbursementWorkflowService.createDisbursementOrder(tenantId, revisionId, creator);
        return ResponseEntity.ok(ApiResponse.success("Tạo lệnh chi lương nháp (DRAFT) thành công!", order));
    }

    @PostMapping("/orders/{id}/sign")
    @PreAuthorize("hasAuthority('disbursement:sign_approve')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> signOrder(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        User signer = authenticatedUserService.getCurrentUser();

        BankDisbursementOrder signed = disbursementWorkflowService.signDisbursementOrder(tenantId, id, signer);
        return ResponseEntity.ok(ApiResponse.success("Ký số phê duyệt lệnh chi lương thành công! Lệnh chi đã chuyển sang trạng thái SIGNED.", signed));
    }

    @PostMapping("/orders/{id}/export-unc")
    @PreAuthorize("hasAuthority('payroll:export_unc')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> exportUnc(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        User exporter = authenticatedUserService.getCurrentUser();

        BankDisbursementOrder exported = disbursementWorkflowService.exportUnc(tenantId, id, exporter);
        return ResponseEntity.ok(ApiResponse.success("Xuất file Ủy nhiệm chi (UNC) thành công! Đang chờ đối soát ngân hàng.", exported));
    }

    @PostMapping("/orders/{id}/reconcile")
    @PreAuthorize("hasAuthority('payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<BankDisbursementOrder>> reconcile(
            @PathVariable Long id,
            @RequestBody Map<String, Object> payload) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();

        boolean success = payload.containsKey("success") && Boolean.parseBoolean(payload.get("success").toString());
        String transactionId = payload.containsKey("transactionId") ? payload.get("transactionId").toString() : null;

        BankDisbursementOrder reconciled = disbursementWorkflowService.reconcilePayment(tenantId, id, success, transactionId, operator);
        return ResponseEntity.ok(ApiResponse.success("Ghi nhận kết quả đối soát thành công!", reconciled));
    }

    @GetMapping("/orders/{id}/items")
    @PreAuthorize("hasAuthority('payroll:read_all')")
    public ResponseEntity<ApiResponse<List<DisbursementItem>>> getItems(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        List<DisbursementItem> items = disbursementItemRepository.findByTenantIdAndOrderId(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success(items));
    }
}
