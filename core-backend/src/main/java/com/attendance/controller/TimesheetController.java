package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.model.TimesheetDeptConfirmation;
import com.attendance.model.TimesheetLine;
import com.attendance.model.TimesheetPeriod;
import com.attendance.model.User;
import com.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.repository.TimesheetLineRepository;
import com.attendance.repository.TimesheetPeriodRepository;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.TimesheetService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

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

    @GetMapping("/period")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> getPeriod(
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year) {
        Long tenantId = dataScopeService.currentTenantId();
        LocalDate now = LocalDate.now();
        int targetMonth = month != null ? month : now.getMonthValue();
        int targetYear = year != null ? year : now.getYear();

        TimesheetPeriod period = timesheetService.getOrCreatePeriod(tenantId, targetMonth, targetYear);
        return ResponseEntity.ok(ApiResponse.success(period));
    }

    @GetMapping("/periods/{periodId}/confirmations")
    public ResponseEntity<ApiResponse<List<TimesheetDeptConfirmation>>> getConfirmations(@PathVariable Long periodId) {
        Long tenantId = dataScopeService.currentTenantId();
        TimesheetPeriod period = periodRepository.findByTenantIdAndId(tenantId, periodId).orElse(null);
        int rev = period != null ? period.getCurrentRevision() : 1;

        List<TimesheetDeptConfirmation> list = confirmationRepository
                .findByTenantIdAndPeriodIdAndRevisionNumber(tenantId, periodId, rev);
        return ResponseEntity.ok(ApiResponse.success(list));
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
            @RequestBody(required = false) Map<String, String> body) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();
        String note = body != null ? body.get("note") : null;

        TimesheetDeptConfirmation result = timesheetService.rejectDepartment(
                tenantId, periodId, departmentId, operator, note);
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối xác nhận bảng công phòng ban!", result));
    }

    @PostMapping("/periods/{periodId}/lock")
    @PreAuthorize("hasAuthority('timesheet:lock_company')")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> lockCompany(@PathVariable Long periodId) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();

        TimesheetPeriod locked = timesheetService.lockCompany(tenantId, periodId, operator);
        return ResponseEntity.ok(ApiResponse.success("Đã khóa bảng công toàn công ty thành công!", locked));
    }

    @PostMapping("/periods/{periodId}/unlock")
    @PreAuthorize("hasAuthority('timesheet:unlock')")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> unlock(@PathVariable Long periodId) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();

        TimesheetPeriod unlocked = timesheetService.unlock(tenantId, periodId, operator);
        return ResponseEntity.ok(ApiResponse.success("Đã mở lại bảng công thành công với Revision mới!", unlocked));
    }

    @GetMapping("/periods/{periodId}/lines")
    public ResponseEntity<ApiResponse<List<TimesheetLine>>> getLines(@PathVariable Long periodId) {
        Long tenantId = dataScopeService.currentTenantId();
        TimesheetPeriod period = periodRepository.findByTenantIdAndId(tenantId, periodId).orElse(null);
        int rev = period != null ? period.getCurrentRevision() : 1;

        List<TimesheetLine> lines = lineRepository
                .findByTenantIdAndPeriodIdAndRevisionNumber(tenantId, periodId, rev);
        return ResponseEntity.ok(ApiResponse.success(lines));
    }
}
