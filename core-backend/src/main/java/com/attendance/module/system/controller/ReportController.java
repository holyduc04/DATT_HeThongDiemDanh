package com.attendance.module.system.controller;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.payroll.dto.PayrollPeriodResponseDTO;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.RbacService;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.DashboardOverviewDTO;
import com.attendance.module.payroll.dto.PayrollResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceLog;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.auth.model.User;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.service.DashboardOverviewService;
import com.attendance.module.system.service.ReportService;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.sql.Date;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final DashboardOverviewService dashboardOverviewService;
    private final AuthenticatedUserService authenticatedUserService;
    private final AttendanceRepository attendanceRepository;
    private final AttendanceLogRepository attendanceLogRepository;
    private final EmployeeRequestRepository employeeRequestRepository;
    private final WorkingDayService workingDayService;
    private final com.attendance.module.auth.service.DataScopeService dataScopeService;
    private final com.attendance.module.auth.service.RbacService rbacService;
    private final AnnualLeaveService annualLeaveService;
    private final EmploymentProfileRepository employmentProfileRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    private boolean isUserWorkingDay(User user, LocalDate date) {
        if (effectiveDayRuleService != null && user != null) {
            return effectiveDayRuleService.resolve(user, date, null).isWorkingDay();
        }
        return workingDayService.isEffectiveWorkingDay(date);
    }

    @GetMapping("/download")
    public ResponseEntity<InputStreamResource> downloadReport(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) Long shiftId,
            @RequestParam(required = false) Long userId) throws IOException {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        String targetDepartment = department;
        if (targetDepartment == null || "Tất cả".equals(targetDepartment)
                || "undefined".equals(targetDepartment)
                || targetDepartment.trim().isEmpty()) {
            targetDepartment = null;
        }

        if (endDate.isBefore(startDate)) throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày kết thúc phải sau ngày bắt đầu");
        var visible = visibleUsers("report:export", "attendance:export");
        if (userId != null) visible.retainAll(java.util.Set.of(userId));
        var stream = reportService.exportAttendanceReport(Date.valueOf(startDate), Date.valueOf(endDate), targetDepartment, shiftId,
                dataScopeService.currentTenantId(), visible);

        String filename = "BaoCaoChamCong_" + startDate + "-" + endDate + ".xlsx";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(new InputStreamResource(stream));
    }

    @GetMapping("/dashboard/overview")
    public ApiResponse<DashboardOverviewDTO> getDashboardOverview(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String department) {
        LocalDate queryDate = (date != null && !date.isBlank()) ? LocalDate.parse(date.trim()) : LocalDate.now();
        User currentUser = authenticatedUserService.getCurrentUser();
        return ApiResponse.success(dashboardOverviewService.getOverview(currentUser, queryDate, department));
    }

    @GetMapping("/daily-records")
    public ApiResponse<List<Map<String, Object>>> getDailyAttendances(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String department,
            @RequestParam(required = false, name = "shiftId") String shiftIdParam,
            @RequestParam(required = false) Long userId) {

        LocalDate queryDate = (date != null && !date.isEmpty())
                ? LocalDate.parse(date)
                : LocalDate.now();
        java.sql.Date sqlDate = java.sql.Date.valueOf(queryDate);

        java.util.Set<Long> visibleUserIds = new java.util.LinkedHashSet<>();
        for (String permission : List.of("attendance:read", "attendance:read_all", "attendance:read_dept", "attendance:read_scope")) {
            visibleUserIds.addAll(dataScopeService.visibleUserIds(permission));
        }
        if (userId != null) {
            visibleUserIds.retainAll(java.util.Set.of(userId));
        }
        List<Attendance> records = visibleUserIds.isEmpty()
                ? java.util.List.of()
                : attendanceRepository.findByDateAndUserIdIn(sqlDate, visibleUserIds);

        if (department != null && !department.isBlank()
                && !"ALL".equalsIgnoreCase(department.trim())
                && !"Tất cả".equalsIgnoreCase(department.trim())
                && !"undefined".equalsIgnoreCase(department.trim())) {
            String targetDept = department.trim();
            records = records.stream()
                    .filter(a -> a.getUser() != null && targetDept.equalsIgnoreCase(a.getUser().getDepartment()))
                    .toList();
        }

        if (shiftIdParam != null && !shiftIdParam.trim().isEmpty() && !"undefined".equals(shiftIdParam)) {
            Long shiftId = Long.parseLong(shiftIdParam);
            records = records.stream()
                    .filter(a -> a.getUser() != null
                            && a.getShift() != null
                            && a.getShift().getId().equals(shiftId))
                    .toList();
        }

        List<Map<String, Object>> responseList = new java.util.ArrayList<>();
        java.text.SimpleDateFormat timeFormat = new java.text.SimpleDateFormat("HH:mm:ss");
        java.text.SimpleDateFormat dateFormat = new java.text.SimpleDateFormat("yyyy-MM-dd");

        Map<Long, String> checkInSnapshots = new HashMap<>();
        Map<Long, String> checkOutSnapshots = new HashMap<>();
        if (attendanceLogRepository != null && !records.isEmpty()) {
            List<Long> attIds = records.stream().map(Attendance::getId).filter(java.util.Objects::nonNull).toList();
            if (!attIds.isEmpty()) {
                for (AttendanceLog attLog : attendanceLogRepository.findByAttendanceIdInOrderByEventTimeAsc(attIds)) {
                    if (attLog.getSnapshotPath() == null) continue;
                    if (attLog.getEventType() == AttendanceLogEventType.CHECK_IN) {
                        checkInSnapshots.put(attLog.getAttendanceId(), attLog.getSnapshotPath());
                    } else if (attLog.getEventType() == AttendanceLogEventType.CHECK_OUT) {
                        checkOutSnapshots.put(attLog.getAttendanceId(), attLog.getSnapshotPath());
                    }
                }
            }
        }

        for (Attendance a : records) {
            if (a.getUser() == null) {
                continue;
            }

            Map<String, Object> map = new HashMap<>();
            map.put("id", a.getId());
            map.put("date", a.getDate() != null ? dateFormat.format(a.getDate()) : "");
            map.put("employeeCode", a.getUser().getEmployeeCode());
            map.put("userId", a.getUser().getId());
            map.put("name", a.getUser().getFullName());
            map.put("email", a.getUser().getEmail());
            map.put("department", a.getUser().getDepartment() != null ? a.getUser().getDepartment() : "Chưa xếp phòng");
            map.put("status", a.getStatus());
            map.put("checkInTime", a.getCheckInTime() != null ? timeFormat.format(a.getCheckInTime()) : "--:--:--");
            map.put("checkOutTime", a.getCheckOutTime() != null ? timeFormat.format(a.getCheckOutTime()) : "--:--:--");
            int worked = a.getWorkedMinutes() != null ? a.getWorkedMinutes() : 0;
            map.put("totalHours", worked);
            map.put("workedMinutes", worked);
            map.put("snapshotPath", checkInSnapshots.get(a.getId()));
            map.put("snapshotOutPath", checkOutSnapshots.get(a.getId()));

            responseList.add(map);
        }

        return ApiResponse.success(responseList);
    }

    @GetMapping("/monthly-stats")
    public ApiResponse<Map<String, Object>> getMonthlyStats() {
        User user = authenticatedUserService.getCurrentUser();
        List<Attendance> records = attendanceRepository.findByUserIdIn(java.util.Set.of(user.getId()));

        int present = 0;
        int leave = 0;

        LocalDate now = LocalDate.now();
        int currentMonth = now.getMonthValue();
        int currentYear = now.getYear();
        int currentDay = now.getDayOfMonth();

        Calendar cal = Calendar.getInstance();
        for (Attendance att : records) {
            if (att.getDate() == null) {
                continue;
            }

            cal.setTime(att.getDate());
            int recordMonth = cal.get(Calendar.MONTH) + 1;
            int recordYear = cal.get(Calendar.YEAR);

            if (recordMonth == currentMonth && recordYear == currentYear) {
                com.attendance.enums.AttendanceStatus status = att.getStatus();
                if (status != null) {
                    if (status == com.attendance.enums.AttendanceStatus.ON_TIME ||
                            status == com.attendance.enums.AttendanceStatus.REMOTE ||
                            status == com.attendance.enums.AttendanceStatus.LATE ||
                            status == com.attendance.enums.AttendanceStatus.EARLY_LEAVE ||
                            status == com.attendance.enums.AttendanceStatus.LATE_AND_EARLY_LEAVE ||
                            status == com.attendance.enums.AttendanceStatus.FORGOT_CHECKOUT ||
                            status == com.attendance.enums.AttendanceStatus.HALF_DAY) {
                        present++;
                    } else if (status == com.attendance.enums.AttendanceStatus.APPROVED_LEAVE) {
                        leave++;
                    }
                }
            }
        }

        int workingDaysUntilToday = 0;
        for (int i = 1; i <= currentDay; i++) {
            LocalDate dateToCheck = now.withDayOfMonth(i);
            if (isUserWorkingDay(user, dateToCheck)) {
                workingDaysUntilToday++;
            }
        }

        int absent = workingDaysUntilToday - (present + leave);
        if (absent < 0) {
            absent = 0;
        }

        Map<String, Object> stats = new HashMap<>();
        stats.put("present", present);
        stats.put("leave", leave);
        stats.put("absent", absent);
        stats.put("currentMonth", currentMonth);

        return ApiResponse.success(stats);
    }

    @GetMapping("/my-stats")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ApiResponse<Map<String, Object>> getMyStats() {
        User user = authenticatedUserService.getCurrentUser();

        LocalDate now = LocalDate.now();
        LocalDate firstDay = now.withDayOfMonth(1);
        LocalDate lastDay = now.withDayOfMonth(now.lengthOfMonth());

        java.sql.Date sqlFirstDay = java.sql.Date.valueOf(firstDay);
        java.sql.Date sqlLastDay = java.sql.Date.valueOf(lastDay);

        long workingDays = attendanceRepository.countWorkingDays(user.getId(), sqlFirstDay, sqlLastDay);

        List<EmployeeRequest> approvedLeaves = employeeRequestRepository
                .findByRequestTypeInAndUserIdOrderByCreatedAtDesc(List.of(EmployeeRequestType.LEAVE), user.getId())
                .stream()
                .filter(l -> l.getStatus() == ApprovalStatus.APPROVED
                        && LeavePayPolicy.NGHI_PHEP.value().equals(
                                EmployeeRequestPayload.parseLeave(l.getPayloadJson()).payPolicy()))
                .filter(l -> !l.getStartDate().after(sqlLastDay) && !l.getEndDate().before(sqlFirstDay))
                .toList();

        long leavesTaken = 0;
        for (EmployeeRequest l : approvedLeaves) {
            if (!l.getDays().isEmpty()) {
                leavesTaken += l.getDays().stream()
                        .filter(day -> "PAID_ANNUAL".equals(day.getPayType()))
                        .filter(day -> !day.getLeaveDate().isBefore(firstDay) && !day.getLeaveDate().isAfter(lastDay))
                        .filter(day -> Boolean.TRUE.equals(day.getCountsAgainstPeriod())
                                || isUserWorkingDay(user, day.getLeaveDate()))
                        .count();
                continue;
            }
            LocalDate start = l.getStartDate().toLocalDate();
            LocalDate end = l.getEndDate().toLocalDate();
            if (start.isBefore(firstDay))
                start = firstDay;
            if (end.isAfter(lastDay))
                end = lastDay;

            LocalDate temp = start;
            while (!temp.isAfter(end)) {
                if (isUserWorkingDay(user, temp)) {
                    leavesTaken++;
                }
                temp = temp.plusDays(1);
            }
        }

        return ApiResponse.success(Map.of(
                "workingDays", workingDays,
                "leaveBalance", Math.max(0, annualLeaveService.balance(user.getId(), now.getYear()).availableDays()),
                "leavesTaken", leavesTaken));
    }

    @GetMapping("/personal-history")
    public ApiResponse<List<Map<String, Object>>> getPersonalHistory(
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year) {
        User loggedInUser = authenticatedUserService.getCurrentUser();
        LocalDate today = LocalDate.now();
        int targetYear = (year != null && year >= 2000 && year <= 2100) ? year : today.getYear();
        int targetMonth = (month != null && month >= 1 && month <= 12) ? month : today.getMonthValue();

        java.time.YearMonth ym = java.time.YearMonth.of(targetYear, targetMonth);
        LocalDate startDate = ym.atDay(1);
        LocalDate endOfMonth = ym.atEndOfMonth();

        List<Attendance> allRecords = attendanceRepository.findByUser(loggedInUser);
        EmploymentProfile profile = employmentProfileRepository.findByUserId(loggedInUser.getId()).orElse(null);
        LocalDate minDate = (profile != null && profile.getStartDate() != null)
                ? profile.getStartDate()
                : allRecords.stream()
                        .map(Attendance::getDate)
                        .filter(java.util.Objects::nonNull)
                        .map(Date::toLocalDate)
                        .min(LocalDate::compareTo)
                        .orElse(today);
        LocalDate maxDate = (profile != null && profile.getEndDate() != null && profile.getEndDate().isBefore(today))
                ? profile.getEndDate()
                : today;

        LocalDate effectiveStart = startDate.isBefore(minDate) ? minDate : startDate;
        LocalDate effectiveEnd = endOfMonth.isAfter(maxDate) ? maxDate : endOfMonth;

        Map<LocalDate, List<Attendance>> byDate = new HashMap<>();
        for (Attendance a : allRecords) {
            if (a.getDate() == null) {
                continue;
            }
            LocalDate d = a.getDate().toLocalDate();
            if (!d.isBefore(effectiveStart) && !d.isAfter(effectiveEnd)) {
                byDate.computeIfAbsent(d, k -> new java.util.ArrayList<>()).add(a);
            }
        }

        java.util.Comparator<Attendance> recordComparator = java.util.Comparator
                .comparing(Attendance::getCheckInTime, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                .thenComparing(Attendance::getId, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()));

        java.text.SimpleDateFormat timeFormat = new java.text.SimpleDateFormat("HH:mm:ss");
        List<Map<String, Object>> responseList = new java.util.ArrayList<>();

        if (!effectiveStart.isAfter(effectiveEnd)) {
            for (LocalDate d = effectiveEnd; !d.isBefore(effectiveStart); d = d.minusDays(1)) {
                boolean isWorking = isUserWorkingDay(loggedInUser, d);
                List<Attendance> dayRecords = byDate.get(d);
                if (dayRecords != null && !dayRecords.isEmpty()) {
                    dayRecords.sort(recordComparator);
                    for (Attendance a : dayRecords) {
                        Map<String, Object> map = new HashMap<>();
                        map.put("id", a.getId());
                        map.put("date", d.toString());
                        map.put("shiftName", a.getShift() != null ? a.getShift().getShiftName() : null);
                        map.put("checkInTime", a.getCheckInTime() != null ? timeFormat.format(a.getCheckInTime()) : null);
                        map.put("checkOutTime", a.getCheckOutTime() != null ? timeFormat.format(a.getCheckOutTime()) : null);
                        map.put("status", a.getStatus() != null ? a.getStatus().name() : "UNKNOWN");
                        map.put("isWorkingDay", isWorking);
                        map.put("isSynthetic", false);
                        map.put("employmentStartDate", minDate.toString());
                        responseList.add(map);
                    }
                } else {
                    Map<String, Object> map = new HashMap<>();
                    map.put("id", "day-" + d);
                    map.put("date", d.toString());
                    map.put("shiftName", null);
                    map.put("checkInTime", null);
                    map.put("checkOutTime", null);
                    if (!isWorking) {
                        map.put("status", "DAY_OFF");
                    } else if (d.equals(today)) {
                        map.put("status", "NOT_CHECKED_IN");
                    } else {
                        map.put("status", AttendanceStatus.ABSENT.name());
                    }
                    map.put("isWorkingDay", isWorking);
                    map.put("isSynthetic", true);
                    map.put("employmentStartDate", minDate.toString());
                    responseList.add(map);
                }
            }
        }
        return ApiResponse.success(responseList);
    }

    @GetMapping("/payroll")
    public ApiResponse<com.attendance.module.payroll.dto.PayrollPeriodResponseDTO> getMonthlyPayroll(
            @RequestParam int month,
            @RequestParam int year) {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        java.util.Set<String> perms = rbacService.getPermissionsForUser(loggedInUser);
        boolean canViewPayroll = List.of("payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve").stream().anyMatch(perms::contains);
        if (!canViewPayroll) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xem bảng lương!");
        }

        com.attendance.module.payroll.dto.PayrollPeriodResponseDTO periodDetails = reportService.getPayrollPeriodDetails(
                month, year, dataScopeService.currentTenantId(), visibleUsers("payroll:read_all", "payroll:calculate", "payroll:verify", "payroll:hr_confirm", "payroll:approve"));

        return ApiResponse.success(periodDetails);
    }

    @PostMapping("/payroll/lock")
    @org.springframework.security.access.prepost.PreAuthorize("hasAuthority('payroll:sign_lock')")
    public ApiResponse<com.attendance.module.payroll.dto.PayrollPeriodResponseDTO> lockMonthlyPayroll(
            @RequestParam int month,
            @RequestParam int year) {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        com.attendance.module.payroll.dto.PayrollPeriodResponseDTO lockedPeriod = reportService.lockPayrollPeriod(
                month, year, dataScopeService.currentTenantId(), loggedInUser);

        return ApiResponse.success("Đã khóa sổ và niêm phong bất biến kỳ lương thành công!", lockedPeriod);
    }

    @GetMapping("/payroll/export")
    public ResponseEntity<InputStreamResource> exportMonthlyPayroll(
            @RequestParam int month,
            @RequestParam int year) {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        java.util.Set<String> perms = rbacService.getPermissionsForUser(loggedInUser);
        boolean canExportPayroll = perms.contains("payroll:export") || perms.contains("payroll:approve");
        if (!canExportPayroll) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xem bảng lương!");
        }

        List<PayrollResponseDTO> payrollList = reportService.getPayrollPeriodDetails(
                month, year, dataScopeService.currentTenantId(),
                visibleUsers("payroll:export")).getRecords();

        var stream = reportService.exportPayrollReport(payrollList, month, year);

        String filename = "BangLuong_" + month + "-" + year + ".xlsx";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(new InputStreamResource(stream));
    }
    private java.util.Set<Long> visibleUsers(String... permissions) {
        var visible = new java.util.LinkedHashSet<Long>();
        for (String permission : permissions) visible.addAll(dataScopeService.visibleUserIds(permission));
        return visible;
    }
}
