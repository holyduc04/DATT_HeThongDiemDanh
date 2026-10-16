package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.model.PayrollLine;
import com.attendance.model.PayrollRevision;
import com.attendance.model.User;
import com.attendance.repository.PayrollLineRepository;
import com.attendance.repository.PayrollRevisionRepository;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.PayrollWorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/payroll/workflow")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class PayrollWorkflowController {

    private final PayrollWorkflowService workflowService;
    private final PayrollRevisionRepository revisionRepository;
    private final PayrollLineRepository lineRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    @PostMapping("/calculate")
    @PreAuthorize("hasAuthority('payroll:calculate')")
    public ResponseEntity<ApiResponse<PayrollRevision>> calculatePayroll(@RequestBody Map<String, Object> payload) {
        Long tenantId = dataScopeService.currentTenantId();
        User maker = authenticatedUserService.getCurrentUser();

        Long timesheetPeriodId = Long.valueOf(payload.get("timesheetPeriodId").toString());
        String runType = payload.containsKey("runType") && payload.get("runType") != null
                ? payload.get("runType").toString() : "REGULAR";

        PayrollRevision revision = workflowService.calculatePayroll(tenantId, timesheetPeriodId, runType, maker);
        return ResponseEntity.ok(ApiResponse.success("Tính toán bảng lương thành công! Bản ghi đã chuyển sang trạng thái CALCULATED.", revision));
    }

    @PostMapping("/revisions/{id}/verify")
    @PreAuthorize("hasAuthority('payroll:verify')")
    public ResponseEntity<ApiResponse<PayrollRevision>> verifyPayroll(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        User checker = authenticatedUserService.getCurrentUser();

        PayrollRevision verified = workflowService.verifyPayroll(tenantId, id, checker);
        return ResponseEntity.ok(ApiResponse.success("Thẩm tra bảng lương thành công! Bản ghi đã chuyển sang trạng thái VERIFIED.", verified));
    }

    @PostMapping("/revisions/{id}/checker-reject")
    @PreAuthorize("hasAuthority('payroll:verify')")
    public ResponseEntity<ApiResponse<PayrollRevision>> rejectByChecker(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        Long tenantId = dataScopeService.currentTenantId();
        User checker = authenticatedUserService.getCurrentUser();
        String reason = body != null ? body.get("reason") : "Không đạt yêu cầu thẩm tra";

        PayrollRevision rejected = workflowService.rejectByChecker(tenantId, id, checker, reason);
        return ResponseEntity.ok(ApiResponse.success("Đã trả về bảng lương về trạng thái DRAFT!", rejected));
    }

    @PostMapping("/revisions/{id}/approve")
    @PreAuthorize("hasAuthority('payroll:approve')")
    public ResponseEntity<ApiResponse<PayrollRevision>> approvePayroll(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        User approver = authenticatedUserService.getCurrentUser();

        PayrollRevision approved = workflowService.approvePayroll(tenantId, id, approver);
        return ResponseEntity.ok(ApiResponse.success("Phê duyệt bảng lương thành công! Bản ghi đã chuyển sang trạng thái APPROVED.", approved));
    }

    @PostMapping("/revisions/{id}/approver-reject")
    @PreAuthorize("hasAuthority('payroll:approve')")
    public ResponseEntity<ApiResponse<PayrollRevision>> rejectByApprover(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        Long tenantId = dataScopeService.currentTenantId();
        User approver = authenticatedUserService.getCurrentUser();
        String reason = body != null ? body.get("reason") : "Không đạt yêu cầu phê duyệt";

        PayrollRevision rejected = workflowService.rejectByApprover(tenantId, id, approver, reason);
        return ResponseEntity.ok(ApiResponse.success("Ban Giám Đốc đã từ chối bảng lương!", rejected));
    }

    @GetMapping("/runs/{runId}/revisions")
    @PreAuthorize("hasAuthority('payroll:read_all')")
    public ResponseEntity<ApiResponse<List<PayrollRevision>>> getRevisions(@PathVariable Long runId) {
        Long tenantId = dataScopeService.currentTenantId();
        List<PayrollRevision> list = revisionRepository
                .findByTenantIdAndRunIdOrderByRevisionNumberDesc(tenantId, runId);
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    @GetMapping("/revisions/{id}/lines")
    @PreAuthorize("hasAuthority('payroll:read_all')")
    public ResponseEntity<ApiResponse<List<PayrollLine>>> getLines(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        List<PayrollLine> list = lineRepository.findByTenantIdAndPayrollRevisionId(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success(list));
    }
}
