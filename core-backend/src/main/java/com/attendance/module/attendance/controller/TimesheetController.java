package com.attendance.module.attendance.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.adjustment.dto.OpenPaidTimesheetAdjustmentRequest;
import com.attendance.module.attendance.dto.RejectTimesheetDepartmentRequest;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.dto.TimesheetPeriodViewDTO;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.exception.AppException;
import jakarta.validation.Valid;
import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.auth.model.User;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.attendance.service.TimesheetService;
import com.attendance.module.attendance.service.TimesheetDraftService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;

@RestController
@RequestMapping("/api/v1/timesheets")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class TimesheetController {

    private final TimesheetService timesheetService;
    private final TimesheetPeriodRepository periodRepository;
    private final TimesheetDeptConfirmationRepository confirmationRepository;
    private final TimesheetLineRepository lineRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;
    private final DepartmentRepository departmentRepository;
    private final TimesheetDraftService draftService;
    private static final List<String> READ_GRANTS = List.of("timesheet:confirm_dept", "timesheet:reject_dept",
            "timesheet:lock_company", "timesheet:unlock", "timesheet:read_locked");
    private static final List<String> DRAFT_GRANTS = List.of("timesheet:confirm_dept", "timesheet:reject_dept",
            "timesheet:lock_company", "timesheet:unlock");

    @GetMapping("/period")
    @PreAuthorize("hasAnyAuthority('timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock', 'timesheet:read_locked')")
    public ResponseEntity<ApiResponse<TimesheetPeriodViewDTO>> getPeriod(
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year) {
        LocalDate now = LocalDate.now();
        int targetMonth = month != null ? month : now.getMonthValue();
        int targetYear = year != null ? year : now.getYear();
        validatePeriod(targetMonth, targetYear);
        TimesheetPeriod period = periodRepository.findByMonthAndYear(targetMonth, targetYear).orElse(null);
        requireVisibleDepartments(period == null ? READ_GRANTS : readGrants(period));
        return ResponseEntity.ok(ApiResponse.success(TimesheetPeriodViewDTO.fromEntity(period)));
    }

    @PostMapping("/periods")
    @PreAuthorize("hasAuthority('timesheet:lock_company')")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> createPeriod(
            @RequestParam Integer month, @RequestParam Integer year) {
        validatePeriod(month, year);
        requireCompanyScope("timesheet:lock_company");
        return ResponseEntity.ok(ApiResponse.success(
                timesheetService.getOrCreatePeriod(dataScopeService.currentTenantId(), month, year)));
    }

    @GetMapping("/periods/{periodId}/confirmations")
    @PreAuthorize("hasAnyAuthority('timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock', 'timesheet:read_locked')")
    public ResponseEntity<ApiResponse<List<TimesheetDeptConfirmation>>> getConfirmations(@PathVariable Long periodId) {
        TimesheetPeriod period = requirePeriod(periodId);
        Set<Long> departments = requireVisibleDepartments(readGrants(period));
        List<TimesheetDeptConfirmation> list = confirmationRepository
                .findByPeriodIdAndRevisionNumber(periodId, period.getCurrentRevision());
        return ResponseEntity.ok(ApiResponse.success(list.stream()
                .filter(item -> departments.contains(item.getDepartmentId())).toList()));
    }

    @PostMapping("/periods/{periodId}/departments/{departmentId}/confirm")
    @PreAuthorize("hasAuthority('timesheet:confirm_dept')")
    public ResponseEntity<ApiResponse<TimesheetDeptConfirmation>> confirmDepartment(
            @PathVariable Long periodId,
            @PathVariable Long departmentId,
            @RequestBody(required = false) Map<String, String> body) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();
        String note = body != null ? body.get("note") : null;

        TimesheetDeptConfirmation result = timesheetService.confirmDepartment(
                tenantId, periodId, departmentId, operator, note);
        return ResponseEntity.ok(ApiResponse.success("Xác nhận bảng công phòng ban thành công!", result));
    }

    @PostMapping("/periods/{periodId}/departments/{departmentId}/reject")
    @PreAuthorize("hasAnyAuthority('timesheet:confirm_dept', 'timesheet:reject_dept')")
    public ResponseEntity<ApiResponse<TimesheetDeptConfirmation>> rejectDepartment(
            @PathVariable Long periodId,
            @PathVariable Long departmentId,
            @Valid @RequestBody RejectTimesheetDepartmentRequest body) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();
        String note = body.note().trim();

        TimesheetDeptConfirmation result = timesheetService.rejectDepartment(
                tenantId, periodId, departmentId, operator, note);
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối xác nhận bảng công phòng ban!", result));
    }

    @PostMapping("/periods/{periodId}/lock")
    @PreAuthorize("hasAuthority('timesheet:lock_company')")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> lockCompany(
            @PathVariable Long periodId,
            @RequestParam(defaultValue = "false") boolean acknowledgeUnconfirmedDepartments) {
        requireCompanyScope("timesheet:lock_company");
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();

        TimesheetPeriod locked = timesheetService.lockCompany(
                tenantId, periodId, operator, acknowledgeUnconfirmedDepartments);
        return ResponseEntity.ok(ApiResponse.success("Đã khóa bảng công toàn công ty thành công!", locked));
    }

    @PostMapping("/periods/{periodId}/unlock")
    @PreAuthorize("hasAuthority('timesheet:unlock')")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> unlock(@PathVariable Long periodId) {
        requireCompanyScope("timesheet:unlock");
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();

        TimesheetPeriod unlocked = timesheetService.unlock(tenantId, periodId, operator);
        return ResponseEntity.ok(ApiResponse.success("Đã mở lại bảng công thành công với Revision mới!", unlocked));
    }

    @PostMapping("/periods/{periodId}/open-adjustment")
    @PreAuthorize("hasAuthority('timesheet:unlock')")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> openPaidAdjustment(
            @PathVariable Long periodId,
            @Valid @RequestBody OpenPaidTimesheetAdjustmentRequest body) {
        requireCompanyScope("timesheet:unlock");
        TimesheetPeriod opened = timesheetService.openPaidAdjustment(
                dataScopeService.currentTenantId(), periodId, authenticatedUserService.getCurrentUser(), body);
        return ResponseEntity.ok(ApiResponse.success("Đã mở kỳ công điều chỉnh sau chi lương", opened));
    }

    @GetMapping("/periods/{periodId}/lines")
    @PreAuthorize("hasAnyAuthority('timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock', 'timesheet:read_locked')")
    public ResponseEntity<ApiResponse<List<TimesheetLine>>> getLines(@PathVariable Long periodId) {
        TimesheetPeriod period = requirePeriod(periodId);
        Set<Long> departments = requireVisibleDepartments(readGrants(period));
        List<TimesheetLine> lines = lineRepository
                .findByPeriodIdAndRevisionNumber(periodId, period.getCurrentRevision());
        return ResponseEntity.ok(ApiResponse.success(lines.stream()
                .filter(item -> departments.contains(item.getDepartmentId())).toList()));
    }

    @GetMapping("/periods/{periodId}/departments/{departmentId}/draft")
    @PreAuthorize("hasAnyAuthority('timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock')")
    public ResponseEntity<ApiResponse<TimesheetDepartmentDraftDTO>> getDepartmentDraft(
            @PathVariable Long periodId, @PathVariable Long departmentId) {
        TimesheetPeriod period = requirePeriod(periodId);
        if (DRAFT_GRANTS.stream().noneMatch(grant -> dataScopeService.canAccessDepartment(departmentId, grant))) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xem công nháp của phòng ban này");
        }
        return ResponseEntity.ok(ApiResponse.success(draftService.preview(period, departmentId)));
    }

    private TimesheetPeriod requirePeriod(Long periodId) {
        return periodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
    }

    private List<String> readGrants(TimesheetPeriod period) {
        return period != null && TimesheetPeriodStatus.LOCKED.matches(period.getStatus())
                ? READ_GRANTS : DRAFT_GRANTS;
    }

    private Set<Long> requireVisibleDepartments(List<String> grants) {
        Set<Long> visible = new LinkedHashSet<>();
        departmentRepository.findAll().forEach(department -> {
            if (grants.stream().anyMatch(grant -> dataScopeService.canAccessDepartment(department.getId(), grant))) {
                visible.add(department.getId());
            }
        });
        if (visible.isEmpty()) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có phạm vi phòng ban được xem bảng công");
        }
        return visible;
    }

    private void requireCompanyScope(String grant) {
        List<Long> all = departmentRepository.findAll().stream().map(department -> department.getId()).toList();
        if (all.isEmpty() || all.stream().anyMatch(id -> !dataScopeService.canAccessDepartment(id, grant))) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quyền tạo kỳ công phải bao phủ toàn bộ phòng ban");
        }
    }

    private void validatePeriod(int month, int year) {
        if (month < 1 || month > 12 || year < 2000 || year > 2100) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Tháng hoặc năm bảng công không hợp lệ");
        }
    }
}
