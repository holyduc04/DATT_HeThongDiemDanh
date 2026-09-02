package com.attendance.controller;

import com.attendance.model.User;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.ReportService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.attendance.model.Attendance;
import com.attendance.model.LeaveRequest;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.LeaveRequestRepository;
import com.attendance.service.WorkingDayService;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:3000,http://localhost:8080}")
public class ReportController {

        @Autowired
        private ReportService reportService;

        @Autowired
        private AuthenticatedUserService authenticatedUserService;
        
        @Autowired
        private AttendanceRepository attendanceRepository;
        
        @Autowired
        private LeaveRequestRepository leaveRequestRepository;
        
        @Autowired
        private WorkingDayService workingDayService;

        @GetMapping("/download")
        public ResponseEntity<?> downloadReport(
                        @RequestParam Date startDate,
                        @RequestParam Date endDate,
                        @RequestParam(required = false) String department,
                        @RequestParam(required = false) Long shiftId,
                        @RequestParam(required = false) Long userId) {

                try {
                        User loggedInUser = authenticatedUserService.getCurrentUser();
                        String role = loggedInUser.getRole() != null ? loggedInUser.getRole() : "ROLE_EMPLOYEE";
                        String targetDepartment = department;

                        if ("ROLE_MANAGER".equals(role)) {
                                targetDepartment = loggedInUser.getDepartment();
                        } else if ("ROLE_EMPLOYEE".equals(role)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                                .body("Bạn không có quyền tải báo cáo này!");
                        } else if ("ROLE_ADMIN".equals(role)) {
                                if (targetDepartment == null || "Tất cả".equals(targetDepartment)
                                                || "undefined".equals(targetDepartment)
                                                || targetDepartment.trim().isEmpty()) {
                                        targetDepartment = null;
                                }
                        }

                        var stream = reportService.exportAttendanceReport(startDate, endDate, targetDepartment,
                                        shiftId);

                        String filename = "BaoCaoChamCong_" + startDate + "-" + endDate + ".xlsx";

                        return ResponseEntity.ok()
                                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                                        "attachment; filename=\"" + filename + "\"")
                                        .contentType(MediaType.parseMediaType(
                                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                                        .body(new InputStreamResource(stream));

                } catch (Exception e) {
                        e.printStackTrace();
                        return ResponseEntity.internalServerError()
                                        .body("Lỗi hệ thống khi tải file: " + e.getMessage());
                }
        }

        @GetMapping("/daily-records")
        public ResponseEntity<?> getDailyAttendances(
                        @RequestParam(required = false) String date,
                        @RequestParam(required = false) String department,
                        @RequestParam(required = false, name = "shiftId") String shiftIdParam,
                        @RequestParam(required = false) Long userId) {
                try {
                        User loggedInUser = authenticatedUserService.getCurrentUser();
                        String role = loggedInUser.getRole() != null ? loggedInUser.getRole() : "ROLE_EMPLOYEE";

                        LocalDate queryDate = (date != null && !date.isEmpty())
                                        ? LocalDate.parse(date)
                                        : LocalDate.now();
                        java.sql.Date sqlDate = java.sql.Date.valueOf(queryDate);

                        List<Attendance> records;
                        if ("ROLE_ADMIN".equals(role)) {
                                if (department != null && !department.isEmpty() && !"undefined".equals(department)
                                                && !"Tất cả".equals(department)) {
                                        records = attendanceRepository.findByDateAndUser_Department(sqlDate, department);
                                } else {
                                        records = attendanceRepository.findByDate(sqlDate);
                                }
                        } else if ("ROLE_MANAGER".equals(role)) {
                                records = attendanceRepository.findByDateAndUser_Department(sqlDate, loggedInUser.getDepartment());
                        } else {
                                records = attendanceRepository.findByDateAndUserId(sqlDate, loggedInUser.getId());
                        }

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
                                map.put("department",
                                                a.getUser().getDepartment() != null ? a.getUser().getDepartment() : "Chưa xếp phòng");
                                map.put("status", a.getStatus());
                                map.put("checkInTime", a.getCheckInTime() != null ? timeFormat.format(a.getCheckInTime()) : "--:--:--");
                                map.put("checkOutTime",
                                                a.getCheckOutTime() != null ? timeFormat.format(a.getCheckOutTime()) : "--:--:--");
                                map.put("totalHours", a.getTotalHours() != null ? a.getTotalHours() : 0);
                                map.put("snapshotPath", a.getSnapshotPath());
                                map.put("snapshotOutPath", a.getSnapshotOutPath());

                                responseList.add(map);
                        }

                        return ResponseEntity.ok(responseList);
                } catch (Exception e) {
                        e.printStackTrace();
                        return ResponseEntity.internalServerError().body("Lỗi Server: " + e.getMessage());
                }
        }

        @GetMapping("/monthly-stats")
        public ResponseEntity<?> getMonthlyStats() {
                User user = authenticatedUserService.getCurrentUser();
                List<Attendance> records = attendanceRepository.findByUser(user);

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
                                String status = att.getStatus() != null ? att.getStatus().toUpperCase() : "";
                                if (status.contains("ON_TIME") || status.contains("ĐÚNG GIỜ") || 
                                    status.contains("LÀM TỪ XA") || status.contains("REMOTE") || 
                                    status.contains("LATE") || status.contains("ĐI MUỘN") || 
                                    status.contains("EARLY_LEAVE") || status.contains("QUÊN CHECK-OUT") || 
                                    status.contains("NỬA NGÀY")) {
                                        present++;
                                } else if (status.contains("CÓ PHÉP")) {
                                        leave++;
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

                return ResponseEntity.ok(stats);
        }

        @GetMapping("/my-stats")
        public ResponseEntity<?> getMyStats() {
                try {
                        User user = authenticatedUserService.getCurrentUser();

                        // Lấy ngày đầu và cuối của tháng hiện tại
                        LocalDate now = LocalDate.now();
                        LocalDate firstDay = now.withDayOfMonth(1);
                        LocalDate lastDay = now.withDayOfMonth(now.lengthOfMonth());

                        java.sql.Date sqlFirstDay = java.sql.Date.valueOf(firstDay);
                        java.sql.Date sqlLastDay = java.sql.Date.valueOf(lastDay);

                        long workingDays = attendanceRepository.countWorkingDays(user.getId(), sqlFirstDay, sqlLastDay);

                        // Lấy danh sách các đơn nghỉ phép đã duyệt trong tháng
                        List<LeaveRequest> approvedLeaves = leaveRequestRepository.findByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                                        .filter(l -> "APPROVED".equals(l.getStatus()) && "NGHI_PHEP".equals(l.getType()))
                                        .filter(l -> !l.getStartDate().after(sqlLastDay) && !l.getEndDate().before(sqlFirstDay))
                                        .toList();

                        long leavesTaken = 0;
                        for (LeaveRequest l : approvedLeaves) {
                                LocalDate start = l.getStartDate().toLocalDate();
                                LocalDate end = l.getEndDate().toLocalDate();
                                // Giới hạn trong tháng hiện tại
                                if (start.isBefore(firstDay)) start = firstDay;
                                if (end.isAfter(lastDay)) end = lastDay;

                                LocalDate temp = start;
                                while (!temp.isAfter(end)) {
                                        if (workingDayService.isWorkingDay(temp)) {
                                                leavesTaken++;
                                        }
                                        temp = temp.plusDays(1);
                                }
                        }

                        return ResponseEntity.ok(Map.of(
                                        "workingDays", workingDays,
                                        "leaveBalance", user.getLeaveBalance() != null ? user.getLeaveBalance() : 0,
                                        "leavesTaken", leavesTaken
                        ));
                } catch (Exception e) {
                        return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
                }
        }

    @GetMapping("/personal-history")
    public ResponseEntity<?> getPersonalHistory() {
        try {
            User loggedInUser = authenticatedUserService.getCurrentUser();
            List<Attendance> records = attendanceRepository.findByUser(loggedInUser);
            
            // Sắp xếp giảm dần theo thời gian check-in (mới nhất lên đầu)
            records.sort((a, b) -> {
                if (b.getCheckInTime() != null && a.getCheckInTime() != null) {
                    return b.getCheckInTime().compareTo(a.getCheckInTime());
                }
                return 0;
            });
            
            // Lấy 30 bản ghi gần nhất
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
            return ResponseEntity.ok(responseList);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Lỗi lấy lịch sử cá nhân: " + e.getMessage()));
        }
    }

        @GetMapping("/payroll")
        public ResponseEntity<?> getMonthlyPayroll(
                @RequestParam int month,
                @RequestParam int year) {
                try {
                        User loggedInUser = authenticatedUserService.getCurrentUser();
                        String role = loggedInUser.getRole() != null ? loggedInUser.getRole() : "ROLE_EMPLOYEE";
                        
                        if (!"ROLE_ADMIN".equals(role) && !"ROLE_MANAGER".equals(role)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Bạn không có quyền xem bảng lương!");
                        }

                        List<com.attendance.dto.PayrollResponseDTO> payrollList = reportService.generateMonthlyPayroll(month, year);
                        
                        // Nếu là Manager, chỉ trả về những người cùng phòng ban
                        if ("ROLE_MANAGER".equals(role)) {
                                payrollList = payrollList.stream()
                                        .filter(p -> p.getDepartment() != null && p.getDepartment().equals(loggedInUser.getDepartment()))
                                        .toList();
                        }

                        return ResponseEntity.ok(payrollList);
                } catch (Exception e) {
                        e.printStackTrace();
                        return ResponseEntity.internalServerError().body("Lỗi Server: " + e.getMessage());
                }
        }

        @GetMapping("/payroll/export")
        public ResponseEntity<?> exportMonthlyPayroll(
                @RequestParam int month,
                @RequestParam int year) {
                try {
                        User loggedInUser = authenticatedUserService.getCurrentUser();
                        String role = loggedInUser.getRole() != null ? loggedInUser.getRole() : "ROLE_EMPLOYEE";
                        
                        if (!"ROLE_ADMIN".equals(role) && !"ROLE_MANAGER".equals(role)) {
                                return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Bạn không có quyền xem bảng lương!");
                        }

                        List<com.attendance.dto.PayrollResponseDTO> payrollList = reportService.generateMonthlyPayroll(month, year);
                        
                        if ("ROLE_MANAGER".equals(role)) {
                                payrollList = payrollList.stream()
                                        .filter(p -> p.getDepartment() != null && p.getDepartment().equals(loggedInUser.getDepartment()))
                                        .toList();
                        }

                        var stream = reportService.exportPayrollReport(payrollList, month, year);

                        String filename = "BangLuong_" + month + "-" + year + ".xlsx";

                        return ResponseEntity.ok()
                                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                                        "attachment; filename=\"" + filename + "\"")
                                        .contentType(MediaType.parseMediaType(
                                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                                        .body(new InputStreamResource(stream));

                } catch (Exception e) {
                        e.printStackTrace();
                        return ResponseEntity.internalServerError().body("Lỗi Server: " + e.getMessage());
                }
        }
}
