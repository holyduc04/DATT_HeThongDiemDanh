package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.PayrollResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Attendance;
import com.attendance.model.LeaveRequest;
import com.attendance.model.User;
import com.attendance.model.UserRole;
import com.attendance.model.ApprovalStatus;
import com.attendance.model.LeaveRequestType;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.LeaveRequestRepository;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.ReportService;
import com.attendance.service.WorkingDayService;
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
    private final AuthenticatedUserService authenticatedUserService;
    private final AttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final WorkingDayService workingDayService;
    private final com.attendance.service.DataScopeService dataScopeService;
    private final com.attendance.service.RbacService rbacService;

    @GetMapping("/download")
    public ResponseEntity<InputStreamResource> downloadReport(
            @RequestParam Date startDate,
            @RequestParam Date endDate,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) Long shiftId,
            @RequestParam(required = false) Long userId) throws IOException {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        UserRole role = UserRole.fromValue(loggedInUser.getRole());
        String targetDepartment = department;

        if (role == UserRole.MANAGER) {
            targetDepartment = loggedInUser.getDepartment();
        } else if (role == UserRole.EMPLOYEE) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền tải báo cáo này!");
        } else if (role == UserRole.ADMIN || role == UserRole.EXECUTIVE) {
            if (targetDepartment == null || "Tất cả".equals(targetDepartment)
                    || "undefined".equals(targetDepartment)
                    || targetDepartment.trim().isEmpty()) {
                targetDepartment = null;
            }
        }

        var stream = reportService.exportAttendanceReport(startDate, endDate, targetDepartment, shiftId,
                dataScopeService.currentTenantId(), dataScopeService.visibleUserIds());

        String filename = "BaoCaoChamCong_" + startDate + "-" + endDate + ".xlsx";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(new InputStreamResource(stream));
    }

    @GetMapping("/daily-records")
    public ApiResponse<List<Map<String, Object>>> getDailyAttendances(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String department,
            @RequestParam(required = false, name = "shiftId") String shiftIdParam,
            @RequestParam(required = false) Long userId) {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        UserRole role = UserRole.fromValue(loggedInUser.getRole());

        LocalDate queryDate = (date != null && !date.isEmpty())
                ? LocalDate.parse(date)
                : LocalDate.now();
        java.sql.Date sqlDate = java.sql.Date.valueOf(queryDate);

        java.util.Set<Long> visibleUserIds = dataScopeService.visibleUserIds();
        if (userId != null) {
            visibleUserIds.retainAll(java.util.Set.of(userId));
        }
        List<Attendance> records = visibleUserIds.isEmpty()
                ? java.util.List.of()
                : attendanceRepository.findByTenantIdAndDateAndUserIdIn(
                        dataScopeService.currentTenantId(), sqlDate, visibleUserIds);

        if (shiftIdParam != null && !shiftIdParam.trim().isEmpty() && !"undefined".equals(shiftIdParam)) {
            Long shiftId = Long.parseLong(shiftIdParam);
            records = records.stream()
                    .filter(a -> a.getUser() != null
                            && a.getUser().getShift() != null
                            && a.getUser().getShift().getId().equals(shiftId))
                    .toList();
        }

        List<Map<String, Object>> responseList = new java.util.ArrayList<>();
        java.text.SimpleDateFormat timeFormat = new java.text.SimpleDateFormat("HH:mm:ss");
        java.text.SimpleDateFormat dateFormat = new java.text.SimpleDateFormat("yyyy-MM-dd");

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
            map.put("totalHours", a.getTotalHours() != null ? a.getTotalHours() : 0);
            map.put("snapshotPath", a.getSnapshotPath());
            map.put("snapshotOutPath", a.getSnapshotOutPath());

            responseList.add(map);
        }

        return ApiResponse.success(responseList);
    }

    @GetMapping("/monthly-stats")
    public ApiResponse<Map<String, Object>> getMonthlyStats() {
        User user = authenticatedUserService.getCurrentUser();
        List<Attendance> records = attendanceRepository.findByTenantIdAndUserIdIn(
                dataScopeService.currentTenantId(), java.util.Set.of(user.getId()));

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
                com.attendance.model.AttendanceStatus status = att.getStatus();
                if (status != null) {
                    if (status == com.attendance.model.AttendanceStatus.ON_TIME ||
                            status == com.attendance.model.AttendanceStatus.REMOTE ||
                            status == com.attendance.model.AttendanceStatus.LATE ||
                            status == com.attendance.model.AttendanceStatus.EARLY_LEAVE ||
                            status == com.attendance.model.AttendanceStatus.LATE_AND_EARLY_LEAVE ||
                            status == com.attendance.model.AttendanceStatus.FORGOT_CHECKOUT ||
                            status == com.attendance.model.AttendanceStatus.HALF_DAY) {
                        present++;
                    } else if (status == com.attendance.model.AttendanceStatus.APPROVED_LEAVE) {
                        leave++;
                    }
                }
            }
        }

        int workingDaysUntilToday = 0;
        for (int i = 1; i <= currentDay; i++) {
            LocalDate dateToCheck = now.withDayOfMonth(i);
            if (workingDayService.isWorkingDay(dateToCheck)) {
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
    public ApiResponse<Map<String, Object>> getMyStats() {
        User user = authenticatedUserService.getCurrentUser();

        LocalDate now = LocalDate.now();
        LocalDate firstDay = now.withDayOfMonth(1);
        LocalDate lastDay = now.withDayOfMonth(now.lengthOfMonth());

        java.sql.Date sqlFirstDay = java.sql.Date.valueOf(firstDay);
        java.sql.Date sqlLastDay = java.sql.Date.valueOf(lastDay);

        long workingDays = attendanceRepository.countWorkingDays(user.getId(), sqlFirstDay, sqlLastDay);

        List<LeaveRequest> approvedLeaves = leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .filter(l -> ApprovalStatus.fromValue(l.getStatus()) == ApprovalStatus.APPROVED
                        && LeaveRequestType.NGHI_PHEP.value().equals(l.getType()))
                .filter(l -> !l.getStartDate().after(sqlLastDay) && !l.getEndDate().before(sqlFirstDay))
                .toList();

        long leavesTaken = 0;
        for (LeaveRequest l : approvedLeaves) {
            LocalDate start = l.getStartDate().toLocalDate();
            LocalDate end = l.getEndDate().toLocalDate();
            if (start.isBefore(firstDay))
                start = firstDay;
            if (end.isAfter(lastDay))
                end = lastDay;

            LocalDate temp = start;
            while (!temp.isAfter(end)) {
                if (workingDayService.isWorkingDay(temp)) {
                    leavesTaken++;
                }
                temp = temp.plusDays(1);
            }
        }

        return ApiResponse.success(Map.of(
                "workingDays", workingDays,
                "leaveBalance", user.getLeaveBalance() != null ? user.getLeaveBalance() : 0,
                "leavesTaken", leavesTaken));
    }

    @GetMapping("/personal-history")
    public ApiResponse<List<Map<String, Object>>> getPersonalHistory() {
        User loggedInUser = authenticatedUserService.getCurrentUser();
        List<Attendance> records = attendanceRepository.findByUser(loggedInUser);

        records.sort((a, b) -> {
            if (b.getCheckInTime() != null && a.getCheckInTime() != null) {
                return b.getCheckInTime().compareTo(a.getCheckInTime());
            }
            return 0;
        });

        if (records.size() > 30) {
            records = records.subList(0, 30);
        }

        java.text.SimpleDateFormat timeFormat = new java.text.SimpleDateFormat("HH:mm:ss");
        java.text.SimpleDateFormat dateFormat = new java.text.SimpleDateFormat("yyyy-MM-dd");

        List<Map<String, Object>> responseList = new java.util.ArrayList<>();
        for (Attendance a : records) {
            Map<String, Object> map = new HashMap<>();
            map.put("id", a.getId());
            map.put("date", a.getDate() != null ? dateFormat.format(a.getDate()) : "");
            map.put("checkInTime", a.getCheckInTime() != null ? timeFormat.format(a.getCheckInTime()) : null);
            map.put("checkOutTime", a.getCheckOutTime() != null ? timeFormat.format(a.getCheckOutTime()) : null);
            map.put("status", a.getStatus() != null ? a.getStatus() : "Chưa xác định");
            responseList.add(map);
        }
        return ApiResponse.success(responseList);
    }

    @GetMapping("/payroll")
    public ApiResponse<com.attendance.dto.PayrollPeriodResponseDTO> getMonthlyPayroll(
            @RequestParam int month,
            @RequestParam int year) {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        UserRole role = UserRole.fromValue(loggedInUser.getRole());

        java.util.Set<String> perms = rbacService.getPermissionsForUser(loggedInUser);
        boolean canViewPayroll = perms.contains("payroll:read_all") || perms.contains("payroll:calculate")
                || perms.contains("payroll:lock")
                || role == UserRole.ADMIN || role == UserRole.EXECUTIVE || role == UserRole.MANAGER;
        if (!canViewPayroll) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xem bảng lương!");
        }

        com.attendance.dto.PayrollPeriodResponseDTO periodDetails = reportService.getPayrollPeriodDetails(
                month, year, dataScopeService.currentTenantId(), dataScopeService.visibleUserIds());

        return ApiResponse.success(periodDetails);
    }

    @PostMapping("/payroll/lock")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyAuthority('payroll:lock', 'ROLE_EXECUTIVE')")
    public ApiResponse<com.attendance.dto.PayrollPeriodResponseDTO> lockMonthlyPayroll(
            @RequestParam int month,
            @RequestParam int year) {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        com.attendance.dto.PayrollPeriodResponseDTO lockedPeriod = reportService.lockPayrollPeriod(
                month, year, dataScopeService.currentTenantId(), loggedInUser);

        return ApiResponse.success("Đã khóa sổ và niêm phong bất biến kỳ lương thành công!", lockedPeriod);
    }

    @GetMapping("/payroll/export")
    public ResponseEntity<InputStreamResource> exportMonthlyPayroll(
            @RequestParam int month,
            @RequestParam int year) {

        User loggedInUser = authenticatedUserService.getCurrentUser();
        UserRole role = UserRole.fromValue(loggedInUser.getRole());

        java.util.Set<String> perms = rbacService.getPermissionsForUser(loggedInUser);
        boolean canExportPayroll = perms.contains("payroll:export") || perms.contains("payroll:approve")
                || role == UserRole.ADMIN || role == UserRole.EXECUTIVE || role == UserRole.MANAGER;
        if (!canExportPayroll) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xem bảng lương!");
        }

        List<PayrollResponseDTO> payrollList = reportService.generateMonthlyPayroll(
                month, year, dataScopeService.currentTenantId(), dataScopeService.visibleUserIds());

        var stream = reportService.exportPayrollReport(payrollList, month, year);

        String filename = "BangLuong_" + month + "-" + year + ".xlsx";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(new InputStreamResource(stream));
    }
}
