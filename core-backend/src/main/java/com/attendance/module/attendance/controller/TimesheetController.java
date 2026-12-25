package com.attendance.module.attendance.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.adjustment.dto.OpenPaidTimesheetAdjustmentRequest;
import com.attendance.module.attendance.dto.RejectTimesheetDepartmentRequest;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.dto.TimesheetDeptConfirmationDTO;
import com.attendance.module.attendance.dto.TimesheetPeriodViewDTO;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.exception.AppException;
import jakarta.validation.Valid;
import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.attendance.service.TimesheetService;
import com.attendance.module.attendance.service.TimesheetDraftService;
import com.attendance.module.workday.application.PeriodWindowService;
import com.attendance.module.workday.domain.model.PeriodWindow;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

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
    private final UserRepository userRepository;
    private final TimesheetDraftService draftService;

    @Autowired(required = false)
    private PeriodWindowService periodWindowService;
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
        if (period != null && periodWindowService != null) {
            PeriodWindow window = periodWindowService.resolveDraftWindow(period, null);
            return ResponseEntity.ok(ApiResponse.success(
                    TimesheetPeriodViewDTO.fromEntity(period, window.startDate(), window.endDate())));
        }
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
    public ResponseEntity<ApiResponse<List<TimesheetDeptConfirmationDTO>>> getConfirmations(@PathVariable Long periodId) {
        TimesheetPeriod period = requirePeriod(periodId);
        Map<Long, Department> visibleDepts = requireVisibleDepartmentMap(readGrants(period));
        List<TimesheetDeptConfirmation> list = confirmationRepository
                .findByPeriodIdAndRevisionNumber(periodId, period.getCurrentRevision())
                .stream()
                .filter(item -> visibleDepts.containsKey(item.getDepartmentId()))
                .toList();
        return ResponseEntity.ok(ApiResponse.success(toConfirmationDTOs(list, visibleDepts)));
    }

    @PostMapping("/periods/{periodId}/departments/{departmentId}/confirm")
    @PreAuthorize("hasAuthority('timesheet:confirm_dept')")
    public ResponseEntity<ApiResponse<TimesheetDeptConfirmationDTO>> confirmDepartment(
            @PathVariable Long periodId,
            @PathVariable Long departmentId,
            @RequestBody(required = false) Map<String, String> body) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();
        String note = body != null ? body.get("note") : null;
        LocalDate cutoffDate = null;
        if (body != null && body.get("cutoffDate") != null && !body.get("cutoffDate").isBlank()) {
            cutoffDate = LocalDate.parse(body.get("cutoffDate").trim());
        }

        TimesheetDeptConfirmation result = cutoffDate == null
                ? timesheetService.confirmDepartment(tenantId, periodId, departmentId, operator, note)
                : timesheetService.confirmDepartment(tenantId, periodId, departmentId, operator, note, cutoffDate);
        return ResponseEntity.ok(ApiResponse.success(
                "Xác nhận bảng công phòng ban thành công!", toConfirmationDTO(result, operator)));
    }

    @PostMapping("/periods/{periodId}/departments/{departmentId}/reject")
    @PreAuthorize("hasAnyAuthority('timesheet:confirm_dept', 'timesheet:reject_dept')")
    public ResponseEntity<ApiResponse<TimesheetDeptConfirmationDTO>> rejectDepartment(
            @PathVariable Long periodId,
            @PathVariable Long departmentId,
            @Valid @RequestBody RejectTimesheetDepartmentRequest body) {
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();
        String note = body.note().trim();

        TimesheetDeptConfirmation result = timesheetService.rejectDepartment(
                tenantId, periodId, departmentId, operator, note);
        return ResponseEntity.ok(ApiResponse.success(
                "Đã từ chối xác nhận bảng công phòng ban!", toConfirmationDTO(result, operator)));
    }

    @PostMapping("/periods/{periodId}/lock")
    @PreAuthorize("hasAuthority('timesheet:lock_company')")
    public ResponseEntity<ApiResponse<TimesheetPeriod>> lockCompany(
            @PathVariable Long periodId,
            @RequestParam(defaultValue = "false") boolean acknowledgeUnconfirmedDepartments,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate cutoffDate) {
        requireCompanyScope("timesheet:lock_company");
        Long tenantId = dataScopeService.currentTenantId();
        User operator = authenticatedUserService.getCurrentUser();

        TimesheetPeriod locked = cutoffDate == null
                ? timesheetService.lockCompany(tenantId, periodId, operator, acknowledgeUnconfirmedDepartments)
                : timesheetService.lockCompany(tenantId, periodId, operator, acknowledgeUnconfirmedDepartments, cutoffDate);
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

    public ResponseEntity<ApiResponse<TimesheetDepartmentDraftDTO>> getDepartmentDraft(
            Long periodId, Long departmentId) {
        return getDepartmentDraft(periodId, departmentId, null);
    }

    @GetMapping("/periods/{periodId}/departments/{departmentId}/draft")
    @PreAuthorize("hasAnyAuthority('timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock')")
    public ResponseEntity<ApiResponse<TimesheetDepartmentDraftDTO>> getDepartmentDraft(
            @PathVariable Long periodId,
            @PathVariable Long departmentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate cutoffDate) {
        TimesheetPeriod period = requirePeriod(periodId);
        if (DRAFT_GRANTS.stream().noneMatch(grant -> dataScopeService.canAccessDepartment(departmentId, grant))) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền xem công nháp của phòng ban này");
        }
        TimesheetDepartmentDraftDTO draft = cutoffDate == null
                ? draftService.preview(period, departmentId)
                : draftService.preview(period, departmentId, cutoffDate);
        return ResponseEntity.ok(ApiResponse.success(draft));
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
        return requireVisibleDepartmentMap(grants).keySet();
    }

    private Map<Long, Department> requireVisibleDepartmentMap(List<String> grants) {
        Map<Long, Department> visible = new LinkedHashMap<>();
        departmentRepository.findAll().forEach(department -> {
            if (grants.stream().anyMatch(grant -> dataScopeService.canAccessDepartment(department.getId(), grant))) {
                visible.put(department.getId(), department);
            }
        });
        if (visible.isEmpty()) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có phạm vi phòng ban được xem bảng công");
        }
        return visible;
    }

    private List<TimesheetDeptConfirmationDTO> toConfirmationDTOs(
            List<TimesheetDeptConfirmation> items,
            Map<Long, Department> fallbackDepartments) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        Set<Long> deptIds = items.stream()
                .map(TimesheetDeptConfirmation::getDepartmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, Department> deptMap = new HashMap<>();
        if (fallbackDepartments != null) {
            deptMap.putAll(fallbackDepartments);
        }
        if (!deptIds.isEmpty()) {
            List<Department> loadedDepts = departmentRepository.findByIdInWithBranch(deptIds);
            if (loadedDepts != null) {
                for (Department dept : loadedDepts) {
                    if (dept != null && dept.getId() != null) {
                        deptMap.put(dept.getId(), dept);
                    }
                }
            }
        }

        Set<Long> confirmerIds = items.stream()
                .map(TimesheetDeptConfirmation::getConfirmedBy)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, String> userNameMap = new HashMap<>();
        if (!confirmerIds.isEmpty()) {
            userRepository.findAllById(confirmerIds).forEach(u -> {
                if (u != null && u.getId() != null) {
                    userNameMap.put(u.getId(), u.getFullName());
                }
            });
        }

        return items.stream()
                .map(item -> TimesheetDeptConfirmationDTO.fromEntity(
                        item,
                        deptMap.get(item.getDepartmentId()),
                        item.getConfirmedBy() != null ? userNameMap.get(item.getConfirmedBy()) : null))
                .toList();
    }

    private TimesheetDeptConfirmationDTO toConfirmationDTO(TimesheetDeptConfirmation item, User operator) {
        if (item == null) {
            return null;
        }
        Department dept = null;
        if (item.getDepartmentId() != null) {
            List<Department> loaded = departmentRepository.findByIdInWithBranch(List.of(item.getDepartmentId()));
            if (loaded != null && !loaded.isEmpty()) {
                dept = loaded.get(0);
            } else {
                dept = departmentRepository.findById(item.getDepartmentId()).orElse(null);
            }
        }
        String confirmedByName = null;
        if (item.getConfirmedBy() != null) {
            if (operator != null && item.getConfirmedBy().equals(operator.getId())) {
                confirmedByName = operator.getFullName();
            } else {
                confirmedByName = userRepository.findById(item.getConfirmedBy())
                        .map(User::getFullName)
                        .orElse(null);
            }
        }
        return TimesheetDeptConfirmationDTO.fromEntity(item, dept, confirmedByName);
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
