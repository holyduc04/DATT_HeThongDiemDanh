package com.attendance.module.payroll.controller;

import com.attendance.enums.ErrorCode;
import com.attendance.enums.PayrollRevisionState;
import com.attendance.exception.AppException;

import com.attendance.module.attendance.model.TimesheetLine;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.payroll.dto.PayrollLineResponseDTO;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.PayrollRun;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.payroll.service.PayrollWorkflowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll/workflow")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class PayrollWorkflowController {

    private final PayrollWorkflowService workflowService;
    private final PayrollRevisionRepository revisionRepository;
    private final PayrollRunRepository runRepository;
    private final TimesheetPeriodRepository timesheetPeriodRepository;
    private final TimesheetLineRepository timesheetLineRepository;
    private final PayrollLineRepository lineRepository;
    private final UserRepository users;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    public record PeriodWorkflowView(Long timesheetPeriodId, String timesheetStatus,
            Integer timesheetCurrentRevision, List<PayrollRun> runs, List<PayrollRevision> revisions) {
        public PeriodWorkflowView(Long timesheetPeriodId, String timesheetStatus,
                List<PayrollRun> runs, List<PayrollRevision> revisions) {
            this(timesheetPeriodId, timesheetStatus, null, runs, revisions);
        }
    }
    public record CalculatePayrollRequest(Long timesheetPeriodId, String runType) {}
    public record RejectPayrollRequest(String reason) {}
    private static final List<String> METADATA_PERMISSIONS = List.of(
            "payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve",
            "disbursement:create", "disbursement:sign_approve", "payroll:export_unc",
            "payroll:reconcile_paid");

    @GetMapping("/periods")
    @PreAuthorize("hasAnyAuthority('payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve', 'disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<PeriodWorkflowView>> getPeriodWorkflow(
            @RequestParam Integer month, @RequestParam Integer year) {
        TimesheetPeriod period = timesheetPeriodRepository.findByMonthAndYear(month, year)
                .orElseThrow(() -> new com.attendance.exception.AppException(
                        com.attendance.enums.ErrorCode.REQ_NOT_FOUND, "Chưa có kỳ bảng công"));
        List<PayrollRun> runs = runRepository.findByTimesheetPeriodIdOrderByCreatedAtDesc(period.getId());
        java.util.Map<String, java.util.Set<Long>> metadataScopes = metadataScopes();
        List<PayrollRevision> revisions = runs.stream()
                .flatMap(run -> revisionRepository.findByRunIdOrderByRevisionNumberDesc(run.getId()).stream())
                .filter(revision -> canViewRevisionMetadata(revision.getId(), metadataScopes))
                .toList();
        java.util.Set<Long> visibleRunIds = revisions.stream().map(PayrollRevision::getRunId)
                .collect(java.util.stream.Collectors.toSet());
        List<PayrollRun> scopedRuns = runs.stream()
                .filter(run -> visibleRunIds.contains(run.getId())).toList();
        boolean canStartCalculation = revisions.isEmpty() && canCalculateWholePeriod(period);
        Long visiblePeriodId = canStartCalculation || !revisions.isEmpty() ? period.getId() : null;
        String visibleStatus = visiblePeriodId == null ? null : period.getStatus().value();
        Integer visibleTimesheetRev = visiblePeriodId == null ? null : period.getCurrentRevision();
        return ResponseEntity.ok(ApiResponse.success(new PeriodWorkflowView(visiblePeriodId,
                visibleStatus, visibleTimesheetRev, scopedRuns, revisions)));
    }

    @PostMapping("/calculate")
    @PreAuthorize("hasAuthority('payroll:calculate')")
    public ResponseEntity<ApiResponse<PayrollRevision>> calculatePayroll(@RequestBody CalculatePayrollRequest payload) {
        Long tenantId = dataScopeService.currentTenantId();
        User maker = authenticatedUserService.getCurrentUser();

        if (payload == null || payload.timesheetPeriodId() == null) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Cần chọn kỳ bảng công để tính lương");
        }
        Long timesheetPeriodId = payload.timesheetPeriodId();
        TimesheetPeriod period = timesheetPeriodRepository.findById(timesheetPeriodId)
                .orElseThrow(() -> new com.attendance.exception.AppException(
                        com.attendance.enums.ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        if (!canCalculateWholePeriod(period)) {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.AUTH_FORBIDDEN,
                    "Không có quyền tính lương cho toàn bộ nhân viên của kỳ công này");
        }
        String runType = payload.runType() == null || payload.runType().isBlank() ? "REGULAR" : payload.runType();

        PayrollRevision revision = workflowService.calculatePayroll(tenantId, timesheetPeriodId, runType, maker);
        return ResponseEntity.ok(ApiResponse.success("Tính toán bảng lương thành công! Bản ghi đã chuyển sang trạng thái CALCULATED.", revision));
    }

    @PostMapping("/revisions/{id}/verify")
    @PreAuthorize("hasAuthority('payroll:verify')")
    public ResponseEntity<ApiResponse<PayrollRevision>> verifyPayroll(@PathVariable Long id) {
        requireFullRevisionScope(id, "payroll:verify");
        Long tenantId = dataScopeService.currentTenantId();
        User checker = authenticatedUserService.getCurrentUser();

        PayrollRevision verified = workflowService.verifyPayroll(tenantId, id, checker);
        return ResponseEntity.ok(ApiResponse.success("Thẩm tra bảng lương thành công! Bản ghi đã chuyển sang trạng thái VERIFIED.", verified));
    }

    @PostMapping("/revisions/{id}/checker-reject")
    @PreAuthorize("hasAuthority('payroll:verify')")
    public ResponseEntity<ApiResponse<PayrollRevision>> rejectByChecker(
            @PathVariable Long id,
            @RequestBody(required = false) RejectPayrollRequest body) {
        requireFullRevisionScope(id, "payroll:verify");
        Long tenantId = dataScopeService.currentTenantId();
        User checker = authenticatedUserService.getCurrentUser();
        String reason = body != null && body.reason() != null ? body.reason() : "Không đạt yêu cầu thẩm tra";

        PayrollRevision rejected = workflowService.rejectByChecker(tenantId, id, checker, reason);
        return ResponseEntity.ok(ApiResponse.success("Đã trả về bảng lương về trạng thái DRAFT!", rejected));
    }

    @PostMapping("/revisions/{id}/hr-confirm")
    @PreAuthorize("hasAuthority('payroll:hr_confirm')")
    public ResponseEntity<ApiResponse<PayrollRevision>> confirmByHr(@PathVariable Long id) {
        requireFullRevisionScope(id, "payroll:hr_confirm");
        PayrollRevision confirmed = workflowService.confirmByHr(id, authenticatedUserService.getCurrentUser());
        return ResponseEntity.ok(ApiResponse.success("HR đã xác nhận bảng lương.", confirmed));
    }

    @PostMapping("/revisions/{id}/hr-reject")
    @PreAuthorize("hasAuthority('payroll:hr_confirm')")
    public ResponseEntity<ApiResponse<PayrollRevision>> rejectByHr(
            @PathVariable Long id, @RequestBody(required = false) RejectPayrollRequest body) {
        requireFullRevisionScope(id, "payroll:hr_confirm");
        String reason = body == null ? null : body.reason();
        PayrollRevision rejected = workflowService.rejectByHr(
                id, authenticatedUserService.getCurrentUser(), reason);
        return ResponseEntity.ok(ApiResponse.success("HR đã trả lại bảng lương để tính bản mới.", rejected));
    }

    @PostMapping("/revisions/{id}/approve")
    @PreAuthorize("hasAuthority('payroll:approve')")
    public ResponseEntity<ApiResponse<PayrollRevision>> approvePayroll(@PathVariable Long id) {
        requireFullRevisionScope(id, "payroll:approve");
        Long tenantId = dataScopeService.currentTenantId();
        User approver = authenticatedUserService.getCurrentUser();

        PayrollRevision approved = workflowService.approvePayroll(tenantId, id, approver);
        return ResponseEntity.ok(ApiResponse.success("Phê duyệt bảng lương thành công! Bản ghi đã chuyển sang trạng thái APPROVED.", approved));
    }

    @PostMapping("/revisions/{id}/approver-reject")
    @PreAuthorize("hasAuthority('payroll:approve')")
    public ResponseEntity<ApiResponse<PayrollRevision>> rejectByApprover(
            @PathVariable Long id,
            @RequestBody(required = false) RejectPayrollRequest body) {
        requireFullRevisionScope(id, "payroll:approve");
        Long tenantId = dataScopeService.currentTenantId();
        User approver = authenticatedUserService.getCurrentUser();
        String reason = body != null && body.reason() != null ? body.reason() : "Không đạt yêu cầu phê duyệt";

        PayrollRevision rejected = workflowService.rejectByApprover(tenantId, id, approver, reason);
        return ResponseEntity.ok(ApiResponse.success("Ban Giám Đốc đã từ chối bảng lương!", rejected));
    }

    @GetMapping("/runs/{runId}/revisions")
    @PreAuthorize("hasAnyAuthority('payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve', 'disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid')")
    public ResponseEntity<ApiResponse<List<PayrollRevision>>> getRevisions(@PathVariable Long runId) {
        Long tenantId = dataScopeService.currentTenantId();
        java.util.Map<String, java.util.Set<Long>> scopes = metadataScopes();
        List<PayrollRevision> list = revisionRepository
                .findByRunIdOrderByRevisionNumberDesc(runId).stream()
                .filter(revision -> canViewRevisionMetadata(revision.getId(), scopes)).toList();
        return ResponseEntity.ok(ApiResponse.success(list));
    }

    @GetMapping("/revisions/{id}/lines")
    @PreAuthorize("hasAnyAuthority('payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve')")
    public ResponseEntity<ApiResponse<List<PayrollLineResponseDTO>>> getLines(@PathVariable Long id) {
        java.util.Set<Long> visible = new java.util.LinkedHashSet<>();
        for (String permission : List.of("payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve")) {
            visible.addAll(dataScopeService.visibleUserIds(permission));
        }
        List<PayrollLine> list = visible.isEmpty() ? List.of()
                : lineRepository.findByPayrollRevisionIdAndUserIdIn(id, visible);
        java.util.Set<Long> userIds = list.stream().map(PayrollLine::getUserId)
                .collect(java.util.stream.Collectors.toSet());
        java.util.Map<Long, String> names = userIds.isEmpty() ? java.util.Map.of()
                : users.findByIdIn(userIds).stream().collect(java.util.stream.Collectors.toMap(
                        User::getId, User::getFullName));
        return ResponseEntity.ok(ApiResponse.success(list.stream()
                .map(line -> PayrollLineResponseDTO.from(line, names.get(line.getUserId())))
                .toList()));
    }

    @GetMapping("/revisions/{id}/lines/{lineId}/detail")
    @PreAuthorize("hasAnyAuthority('payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve')")
    public ResponseEntity<ApiResponse<com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO>> getLineDetail(
            @PathVariable Long id, @PathVariable Long lineId) {
        java.util.Set<Long> visible = new java.util.LinkedHashSet<>();
        for (String permission : List.of("payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve")) {
            visible.addAll(dataScopeService.visibleUserIds(permission));
        }
        PayrollLine line = lineRepository.findById(lineId)
                .filter(item -> java.util.Objects.equals(item.getPayrollRevisionId(), id))
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy dòng lương trong bản lương này"));
        if (!visible.contains(line.getUserId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xem chi tiết phiếu lương của nhân viên này");
        }
        return ResponseEntity.ok(ApiResponse.success(workflowService.getPayrollLineDetail(id, lineId)));
    }

    @GetMapping("/my/payslips")
    @PreAuthorize("hasAuthority('payroll:read_own')")
    public ResponseEntity<ApiResponse<List<PayrollLineResponseDTO>>> getMyPayslips(
            @RequestParam Integer month, @RequestParam Integer year) {
        User current = authenticatedUserService.getCurrentUser();
        TimesheetPeriod period = timesheetPeriodRepository.findByMonthAndYear(month, year)
                .orElseThrow(() -> new com.attendance.exception.AppException(
                        com.attendance.enums.ErrorCode.REQ_NOT_FOUND, "Chưa có kỳ bảng công"));
        List<PayrollLineResponseDTO> slips = runRepository.findByTimesheetPeriodIdOrderByCreatedAtDesc(period.getId())
                .stream().filter(run -> "REGULAR".equals(run.getRunType()))
                .flatMap(run -> revisionRepository.findByRunIdOrderByRevisionNumberDesc(run.getId()).stream())
                .filter(revision -> revision.getState() == com.attendance.enums.PayrollRevisionState.APPROVED
                        || revision.getState() == com.attendance.enums.PayrollRevisionState.PAID)
                .findFirst().map(revision -> lineRepository.findByPayrollRevisionIdAndUserIdIn(
                        revision.getId(), java.util.List.of(current.getId())).stream()
                        .map(line -> PayrollLineResponseDTO.from(line, current.getFullName())).toList())
                .orElse(List.of());
        return ResponseEntity.ok(ApiResponse.success(slips));
    }

    @GetMapping("/my/payslips/{lineId}/detail")
    @PreAuthorize("hasAuthority('payroll:read_own')")
    public ResponseEntity<ApiResponse<com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO>> getMyPayslipDetail(
            @PathVariable Long lineId) {
        User current = authenticatedUserService.getCurrentUser();
        PayrollLine line = lineRepository.findById(lineId)
                .filter(item -> java.util.Objects.equals(item.getUserId(), current.getId()))
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy phiếu lương của bạn"));
        PayrollRevision revision = revisionRepository.findById(line.getPayrollRevisionId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản lương"));
        if (revision.getState() != PayrollRevisionState.APPROVED && revision.getState() != PayrollRevisionState.PAID) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Phiếu lương chưa được phê duyệt");
        }
        return ResponseEntity.ok(ApiResponse.success(workflowService.getPayrollLineDetail(revision.getId(), line.getId())));
    }

    @GetMapping("/my/revisions/{revisionId}/detail")
    @PreAuthorize("hasAuthority('payroll:read_own')")
    public ResponseEntity<ApiResponse<com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO>> getMyRevisionPayslipDetail(
            @PathVariable Long revisionId) {
        User current = authenticatedUserService.getCurrentUser();
        PayrollRevision revision = revisionRepository.findById(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản lương"));
        if (revision.getState() != PayrollRevisionState.APPROVED && revision.getState() != PayrollRevisionState.PAID) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Phiếu lương chưa được phê duyệt");
        }
        PayrollLine line = lineRepository.findByPayrollRevisionIdAndUserId(revisionId, current.getId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy phiếu lương của bạn trong bản lương này"));
        return ResponseEntity.ok(ApiResponse.success(workflowService.getPayrollLineDetail(revision.getId(), line.getId())));
    }

    private void requireFullRevisionScope(Long revisionId, String permission) {
        java.util.Set<Long> visible = dataScopeService.visibleUserIds(permission);
        List<PayrollLine> lines = lineRepository.findByPayrollRevisionId(revisionId);
        if (lines.isEmpty() || lines.stream().anyMatch(line -> !visible.contains(line.getUserId()))) {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.AUTH_FORBIDDEN,
                    "Không có quyền xử lý toàn bộ nhân viên trong bản lương này");
        }
    }

    private java.util.Map<String, java.util.Set<Long>> metadataScopes() {
        java.util.Map<String, java.util.Set<Long>> scopes = new java.util.LinkedHashMap<>();
        for (String permission : METADATA_PERMISSIONS) {
            scopes.put(permission, dataScopeService.visibleUserIds(permission));
        }
        return scopes;
    }

    private boolean canCalculateWholePeriod(TimesheetPeriod period) {
        List<com.attendance.module.attendance.model.TimesheetLine> periodLines = timesheetLineRepository
                .findByPeriodIdAndRevisionNumber(period.getId(), period.getCurrentRevision());
        return !periodLines.isEmpty() && periodLines.stream().allMatch(line ->
                dataScopeService.canAccessUser(line.getUserId(), "payroll:calculate"));
    }

    private boolean canViewRevisionMetadata(Long revisionId,
            java.util.Map<String, java.util.Set<Long>> scopes) {
        long totalLines = lineRepository.countByPayrollRevisionId(revisionId);
        if (totalLines == 0) return false;
        for (java.util.Set<Long> visible : scopes.values()) {
            if (!visible.isEmpty()
                    && lineRepository.countByPayrollRevisionIdAndUserIdIn(revisionId, visible) == totalLines) {
                return true;
            }
        }
        return false;
    }
}
