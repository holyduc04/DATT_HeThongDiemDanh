package com.attendance.service;

import com.attendance.model.Attendance;
import com.attendance.model.AttendanceStatus;
import com.attendance.repository.AttendanceRepository;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import com.attendance.repository.UserRepository;
import com.attendance.model.User;
import com.attendance.model.UserRole;
import com.attendance.model.AccountStatus;
import com.attendance.dto.PayrollResponseDTO;
import lombok.RequiredArgsConstructor;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class ReportService {

    private final AttendanceRepository attendanceRepository;
    private final UserRepository userRepository;
    private final WorkingDayService workingDayService;
    private final com.attendance.repository.PayrollPeriodRepository payrollPeriodRepository;
    private final com.attendance.repository.PayrollSnapshotRepository payrollSnapshotRepository;

    @Value("${attendance.policy.penalty-per-incident:50000}")
    private long penaltyPerIncident;

    @Value("${attendance.policy.standard-work-hours-per-day:8}")
    private int standardWorkHoursPerDay;

    @Value("${attendance.policy.ot-multiplier:1.5}")
    private double otMultiplier;

    /**
     * Compatibility entry point for existing unit tests/internal callers.
     * HTTP endpoints must use the tenant-scoped overload below.
     */
    public List<PayrollResponseDTO> generateMonthlyPayroll(int month, int year) {
        return generateMonthlyPayroll(month, year, null, null);
    }

    public List<PayrollResponseDTO> generateMonthlyPayroll(int month, int year, Long tenantId,
            Collection<Long> visibleUserIds) {
        // Lấy ngày đầu và cuối của tháng
        Calendar cal = Calendar.getInstance();
        cal.set(year, month - 1, 1, 0, 0, 0);
        java.util.Date utilStartDate = cal.getTime();
        Date startDate = new Date(utilStartDate.getTime());

        cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH));
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        Date endDate = new Date(cal.getTimeInMillis());

        // Lấy danh sách tất cả nhân viên (loại trừ INACTIVE)
        List<User> users = (tenantId == null
                ? userRepository.findAll()
                : userRepository.findByTenantIdAndIdIn(tenantId, visibleUserIds)).stream()
                .filter(u -> AccountStatus.fromValue(u.getStatus()) != AccountStatus.INACTIVE
                        && UserRole.fromValue(u.getRole()) != UserRole.ADMIN)
                .collect(Collectors.toList());

        List<Attendance> monthlyAttendances = tenantId == null
                ? attendanceRepository.findByDateBetween(startDate, endDate)
                : attendanceRepository.findByTenantIdAndDateBetweenAndUserIdIn(
                        tenantId, startDate, endDate, visibleUserIds);

        Map<Long, List<Attendance>> attendanceByUser = monthlyAttendances.stream()
                .filter(a -> a.getUser() != null)
                .collect(Collectors.groupingBy(a -> a.getUser().getId()));

        List<PayrollResponseDTO> payrollList = new ArrayList<>();
        
        LocalDate startLocalDate = LocalDate.of(year, month, 1);
        LocalDate endLocalDate = startLocalDate.withDayOfMonth(startLocalDate.lengthOfMonth());
        int standardDays = 0;
        for (LocalDate date = startLocalDate; !date.isAfter(endLocalDate); date = date.plusDays(1)) {
            if (workingDayService.isWorkingDay(date)) {
                standardDays++;
            }
        }
        if (standardDays == 0) standardDays = 1; // Ngăn chia cho 0 nếu cấu hình sai

        for (User u : users) {
            List<Attendance> records = attendanceByUser.getOrDefault(u.getId(), new ArrayList<>());

            double paidDays = 0;
            int lateDays = 0;
            int earlyLeaveDays = 0;
            int absentDays = 0;
            int totalOtMinutes = 0;

            for (Attendance record : records) {
                AttendanceStatus status = record.getStatus();
                if (status == null) {
                    continue;
                }

                switch (status) {
                    case LATE_AND_EARLY_LEAVE:
                        paidDays += 1.0;
                        lateDays++;
                        earlyLeaveDays++;
                        break;
                    case LATE:
                        paidDays += 1.0;
                        lateDays++;
                        break;
                    case EARLY_LEAVE:
                        paidDays += 1.0;
                        earlyLeaveDays++;
                        break;
                    case ON_TIME:
                    case REMOTE:
                    case APPROVED_LEAVE:
                        paidDays += 1.0;
                        break;
                    case HALF_DAY:
                        paidDays += 0.5;
                        break;
                    case FORGOT_CHECKOUT:
                        paidDays += 0.5;
                        lateDays++;
                        break;
                    case ABSENT:
                        absentDays++;
                        break;
                    default:
                        // PENDING_REMOTE, OUT_TIME, REJECTED không tính công
                        break;
                }

                // Tính toán giờ làm thêm (OT) tích lũy trong tháng
                int standardMinutes = standardWorkHoursPerDay * 60;
                if (record.getTotalHours() != null && record.getTotalHours() > standardMinutes) {
                    totalOtMinutes += (record.getTotalHours() - standardMinutes);
                }
            }

            Long baseSalary = u.getBaseSalary() != null ? u.getBaseSalary() : 10000000L;
            double dailyRateExact = (double) baseSalary / standardDays;
            double hourlyRate = dailyRateExact / standardWorkHoursPerDay;

            double totalOtHours = Math.round((totalOtMinutes / 60.0) * 10.0) / 10.0;
            Long dailyRate = Math.round(dailyRateExact);
            Long penaltyAmount = (lateDays + earlyLeaveDays) * penaltyPerIncident;
            Long otSalary = Math.round(totalOtHours * hourlyRate * otMultiplier);

            Long baseEarnedSalary = Math.round(dailyRateExact * paidDays);
            Long actualSalary = baseEarnedSalary + otSalary;
            Long finalSalary = Math.max(0L, actualSalary - penaltyAmount);

            PayrollResponseDTO dto = PayrollResponseDTO.builder()
                    .userId(u.getId())
                    .employeeCode(u.getEmployeeCode())
                    .fullName(u.getFullName())
                    .department(u.getDepartment())
                    .baseSalary(baseSalary)
                    .standardDays(standardDays)
                    .paidDays(paidDays)
                    .lateDays(lateDays)
                    .earlyLeaveDays(earlyLeaveDays)
                    .absentDays(absentDays)
                    .totalOtHours(totalOtHours)
                    .otSalary(otSalary)
                    .dailyRate(dailyRate)
                    .penaltyAmount(penaltyAmount)
                    .actualSalary(actualSalary)
                    .finalSalary(finalSalary)
                    .build();
            payrollList.add(dto);
        }

        return payrollList;
    }

    public ByteArrayInputStream exportAttendanceReport(Date startDate, Date endDate, String department, Long shiftId,
            Long tenantId, Collection<Long> visibleUserIds)
            throws IOException {

        List<Attendance> records;

        // 1. Lọc theo khoảng thời gian và Phòng ban (Phân quyền Admin/Manager)
        if (department != null && !department.isEmpty() && !"Tất cả".equals(department)) {
            records = attendanceRepository.findByTenantIdAndDateBetweenAndUserIdIn(
                    tenantId, startDate, endDate, visibleUserIds).stream()
                    .filter(a -> a.getUser() != null && department.equals(a.getUser().getDepartment()))
                    .toList();
        } else {
            records = attendanceRepository.findByTenantIdAndDateBetweenAndUserIdIn(
                    tenantId, startDate, endDate, visibleUserIds);
        }

        // 2. Lọc tiếp theo Ca làm việc (Dùng Stream filter)
        if (shiftId != null) {
            records = records.stream()
                    .filter(a -> a.getUser() != null
                            && a.getUser().getShift() != null
                            && a.getUser().getShift().getId().equals(shiftId))
                    .toList();
        }

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            // ==========================================
            // KHỞI TẠO CÁC STYLE DÙNG CHUNG CHO TẤT CẢ CÁC SHEET
            // ==========================================
            // Style 1: Tiêu đề in đậm, bôi nền xám
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            // Style 2: Chữ màu ĐỎ IN ĐẬM cho trạng thái "LATE", "VẮNG MẶT"
            CellStyle lateStyle = workbook.createCellStyle();
            Font lateFont = workbook.createFont();
            lateFont.setColor(IndexedColors.RED.getIndex());
            lateFont.setBold(true);
            lateStyle.setFont(lateFont);

            // Style 3: Chữ màu XANH IN ĐẬM cho trạng thái "ON_TIME"
            CellStyle onTimeStyle = workbook.createCellStyle();
            Font onTimeFont = workbook.createFont();
            onTimeFont.setColor(IndexedColors.GREEN.getIndex());
            onTimeFont.setBold(true);
            onTimeStyle.setFont(onTimeFont);

            java.text.SimpleDateFormat timeFormat = new java.text.SimpleDateFormat("HH:mm:ss");

            // ==========================================
            // XỬ LÝ DỮ LIỆU: Gom nhóm theo phòng ban
            // ==========================================
            Map<String, List<Attendance>> groupedByDept = records.stream()
                    .collect(Collectors.groupingBy(a -> (a.getUser() != null && a.getUser().getDepartment() != null
                            && !a.getUser().getDepartment().isEmpty())
                                    ? a.getUser().getDepartment()
                                    : "Chưa xếp phòng"));

            // ==========================================
            // SHEET 1: TỔNG QUAN THỐNG KÊ
            // ==========================================
            Sheet summarySheet = workbook.createSheet("Tổng Quan");
            Row sumHeader = summarySheet.createRow(0);
            String[] sumColumns = { "Phòng Ban", "Tổng Ca", "Đúng Giờ", "Đi Muộn", "Về Sớm", "Vắng Mặt", "Có Phép", "Làm Từ Xa" };

            for (int i = 0; i < sumColumns.length; i++) {
                Cell cell = sumHeader.createCell(i);
                cell.setCellValue(sumColumns[i]);
                cell.setCellStyle(headerStyle);
            }

            int sumRowIdx = 1;
            for (Map.Entry<String, List<Attendance>> entry : groupedByDept.entrySet()) {
                String deptName = entry.getKey();
                List<Attendance> deptRecords = entry.getValue();

                long onTime = deptRecords.stream().filter(
                        r -> r.getStatus() == AttendanceStatus.ON_TIME || r.getStatus() == AttendanceStatus.APPROVED_LEAVE)
                        .count();
                long late = deptRecords.stream().filter(
                        r -> r.getStatus() == AttendanceStatus.LATE || r.getStatus() == AttendanceStatus.LATE_AND_EARLY_LEAVE || r.getStatus() == AttendanceStatus.FORGOT_CHECKOUT)
                        .count();
                long early = deptRecords.stream().filter(
                        r -> r.getStatus() == AttendanceStatus.EARLY_LEAVE || r.getStatus() == AttendanceStatus.LATE_AND_EARLY_LEAVE)
                        .count();
                long absent = deptRecords.stream().filter(r -> r.getStatus() == AttendanceStatus.ABSENT).count();
                long leave = deptRecords.stream().filter(r -> r.getStatus() == AttendanceStatus.APPROVED_LEAVE).count();
                long remote = deptRecords.stream().filter(r -> r.getStatus() == AttendanceStatus.REMOTE).count();

                Row row = summarySheet.createRow(sumRowIdx++);
                row.createCell(0).setCellValue(deptName);
                row.createCell(1).setCellValue(deptRecords.size());
                row.createCell(2).setCellValue(onTime);
                row.createCell(3).setCellValue(late);
                row.createCell(4).setCellValue(early);
                row.createCell(5).setCellValue(absent);
                row.createCell(6).setCellValue(leave);
                row.createCell(7).setCellValue(remote);
            }

            // Auto-fit các cột cho Sheet Tổng Quan
            for (int i = 0; i < sumColumns.length; i++) {
                summarySheet.autoSizeColumn(i);
            }

            // ==========================================
            // CÁC SHEET CHI TIẾT THEO PHÒNG BAN
            // ==========================================
            String[] columns = { "Ngày", "Mã NV", "Họ Tên", "Phòng Ban", "Giờ Vào", "Giờ Ra", "Tổng Giờ",
                    "Trạng Thái" };

            for (Map.Entry<String, List<Attendance>> entry : groupedByDept.entrySet()) {
                String deptName = entry.getKey();
                List<Attendance> deptRecords = entry.getValue();

                // Đảm bảo tên sheet an toàn cho Excel (Dưới 31 ký tự, không chứa ký tự đặc biệt)
                String safeSheetName = deptName.replaceAll("[/?*\\[\\]\\\\]", "_");
                if (safeSheetName.length() > 30) {
                    safeSheetName = safeSheetName.substring(0, 27) + "...";
                }

                Sheet sheet = workbook.createSheet(safeSheetName);

                // Ghi Header cho sheet
                Row headerRow = sheet.createRow(0);
                for (int i = 0; i < columns.length; i++) {
                    Cell cell = headerRow.createCell(i);
                    cell.setCellValue(columns[i]);
                    cell.setCellStyle(headerStyle);
                }

                int rowIdx = 1;
                for (Attendance log : deptRecords) {
                    Row row = sheet.createRow(rowIdx++);

                    row.createCell(0).setCellValue(log.getDate() != null ? log.getDate().toString() : "");
                    row.createCell(1).setCellValue(log.getUser() != null ? log.getUser().getEmployeeCode() : "");
                    row.createCell(2).setCellValue(log.getUser() != null ? log.getUser().getFullName() : "N/A");
                    row.createCell(3).setCellValue(deptName);
                    row.createCell(4)
                            .setCellValue(log.getCheckInTime() != null ? timeFormat.format(log.getCheckInTime()) : "-");
                    row.createCell(5).setCellValue(
                            log.getCheckOutTime() != null ? timeFormat.format(log.getCheckOutTime()) : "-");

                    // Thuật toán tính số giờ làm việc thực tế (ưu tiên số phút chuẩn hóa trong CSDL)
                    String totalHours = "--";
                    if (log.getTotalHours() != null && log.getTotalHours() > 0) {
                        int minutes = log.getTotalHours();
                        totalHours = (minutes / 60) + "h " + (minutes % 60) + "m";
                    } else if (log.getCheckInTime() != null && log.getCheckOutTime() != null) {
                        long diffInMillies = Math.abs(log.getCheckOutTime().getTime() - log.getCheckInTime().getTime());
                        long diffMinutes = diffInMillies / (60 * 1000);
                        totalHours = (diffMinutes / 60) + "h " + (diffMinutes % 60) + "m";
                    }
                    row.createCell(6).setCellValue(totalHours);

                    // Tô màu tự động cho cột Trạng Thái
                    Cell statusCell = row.createCell(7);
                    AttendanceStatus statusEnum = log.getStatus();
                    String statusText = statusEnum != null ? statusEnum.getDescription() : "";
                    statusCell.setCellValue(statusText);

                    if (statusEnum == AttendanceStatus.LATE || statusEnum == AttendanceStatus.LATE_AND_EARLY_LEAVE
                            || statusEnum == AttendanceStatus.EARLY_LEAVE || statusEnum == AttendanceStatus.ABSENT
                            || statusEnum == AttendanceStatus.FORGOT_CHECKOUT) {
                        statusCell.setCellStyle(lateStyle);
                    } else if (statusEnum == AttendanceStatus.ON_TIME || statusEnum == AttendanceStatus.REMOTE
                            || statusEnum == AttendanceStatus.APPROVED_LEAVE) {
                        statusCell.setCellStyle(onTimeStyle);
                    }
                }

                // Tính năng Auto-fit cho Sheet Chi tiết
                for (int i = 0; i < columns.length; i++) {
                    sheet.autoSizeColumn(i);
                }
            }

            workbook.write(out);
            return new ByteArrayInputStream(out.toByteArray());
        }
    }

    public ByteArrayInputStream exportPayrollReport(List<PayrollResponseDTO> payrollList, int month, int year) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Bảng Lương");

            // Header Style
            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.LIGHT_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font headerFont = workbook.createFont();
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            headerStyle.setBorderTop(BorderStyle.THIN);
            headerStyle.setBorderLeft(BorderStyle.THIN);
            headerStyle.setBorderRight(BorderStyle.THIN);

            // Content Style
            CellStyle rowStyle = workbook.createCellStyle();
            rowStyle.setBorderBottom(BorderStyle.THIN);
            rowStyle.setBorderTop(BorderStyle.THIN);
            rowStyle.setBorderLeft(BorderStyle.THIN);
            rowStyle.setBorderRight(BorderStyle.THIN);

            CellStyle penaltyStyle = workbook.createCellStyle();
            penaltyStyle.cloneStyleFrom(rowStyle);
            Font penaltyFont = workbook.createFont();
            penaltyFont.setColor(IndexedColors.RED.getIndex());
            penaltyStyle.setFont(penaltyFont);

            CellStyle violationStyle = workbook.createCellStyle();
            violationStyle.cloneStyleFrom(rowStyle);
            Font violationFont = workbook.createFont();
            violationFont.setColor(IndexedColors.ORANGE.getIndex());
            violationFont.setBold(true);
            violationStyle.setFont(violationFont);

            CellStyle salaryStyle = workbook.createCellStyle();
            salaryStyle.cloneStyleFrom(rowStyle);
            Font salaryFont = workbook.createFont();
            salaryFont.setColor(IndexedColors.DARK_GREEN.getIndex());
            salaryFont.setBold(true);
            salaryStyle.setFont(salaryFont);

            String[] columns = { "Mã NV", "Họ Tên", "Phòng Ban", "Lương Cơ Bản", "Ngày Công (Làm/Chuẩn)", "Vi Phạm (Muộn/Vắng)", "Phạt", "Thực Nhận" };
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < columns.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columns[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowIdx = 1;
            for (PayrollResponseDTO dto : payrollList) {
                Row row = sheet.createRow(rowIdx++);
                
                Cell c0 = row.createCell(0); c0.setCellValue(dto.getEmployeeCode() != null ? dto.getEmployeeCode() : ""); c0.setCellStyle(rowStyle);
                Cell c1 = row.createCell(1); c1.setCellValue(dto.getFullName() != null ? dto.getFullName() : ""); c1.setCellStyle(rowStyle);
                Cell c2 = row.createCell(2); c2.setCellValue(dto.getDepartment() != null ? dto.getDepartment() : ""); c2.setCellStyle(rowStyle);
                Cell c3 = row.createCell(3); c3.setCellValue(dto.getBaseSalary()); c3.setCellStyle(rowStyle);
                Cell c4 = row.createCell(4); c4.setCellValue(dto.getPaidDays() + " / " + dto.getStandardDays()); c4.setCellStyle(rowStyle);
                
                Cell c5 = row.createCell(5); c5.setCellValue(dto.getLateDays() + " / " + dto.getAbsentDays()); 
                c5.setCellStyle((dto.getLateDays() > 0 || dto.getAbsentDays() > 0) ? violationStyle : rowStyle);
                
                Cell c6 = row.createCell(6); c6.setCellValue(dto.getPenaltyAmount()); 
                c6.setCellStyle(dto.getPenaltyAmount() > 0 ? penaltyStyle : rowStyle);
                
                Cell c7 = row.createCell(7); c7.setCellValue(dto.getFinalSalary()); 
                c7.setCellStyle(dto.getFinalSalary() > 0 ? salaryStyle : rowStyle);
            }

            for (int i = 0; i < columns.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            return new ByteArrayInputStream(out.toByteArray());
        } catch (IOException e) {
            throw new RuntimeException("Lỗi khi tạo file Excel Bảng Lương", e);
        }
    }

    public com.attendance.dto.PayrollPeriodResponseDTO getPayrollPeriodDetails(int month, int year, Long tenantId, Collection<Long> visibleUserIds) {
        var periodOpt = payrollPeriodRepository.findByTenantIdAndMonthAndYear(tenantId, month, year);
        if (periodOpt.isPresent() && "LOCKED".equalsIgnoreCase(periodOpt.get().getStatus())) {
            var period = periodOpt.get();
            var snapshots = payrollSnapshotRepository.findByPeriodIdAndUserIdIn(period.getId(), visibleUserIds);
            var dtos = snapshots.stream().map(s -> com.attendance.dto.PayrollResponseDTO.builder()
                    .userId(s.getUser().getId())
                    .employeeCode(s.getEmployeeCode())
                    .fullName(s.getFullName())
                    .department(s.getDepartment())
                    .baseSalary(s.getBaseSalary())
                    .standardDays(s.getStandardDays())
                    .paidDays(s.getPaidDays())
                    .lateDays(s.getLateDays())
                    .earlyLeaveDays(s.getEarlyLeaveDays())
                    .absentDays(s.getAbsentDays())
                    .totalOtHours(s.getTotalOtHours())
                    .otSalary(s.getOtSalary())
                    .dailyRate(s.getDailyRate())
                    .penaltyAmount(s.getPenaltyAmount())
                    .actualSalary(s.getActualSalary())
                    .finalSalary(s.getFinalSalary())
                    .build()).toList();
            return com.attendance.dto.PayrollPeriodResponseDTO.builder()
                    .month(month)
                    .year(year)
                    .status(period.getStatus())
                    .totalEmployees(period.getTotalEmployees())
                    .totalFund(period.getTotalFund())
                    .totalPenalty(period.getTotalPenalty())
                    .lockedByName(period.getLockedByName())
                    .lockedAt(period.getLockedAt())
                    .records(dtos)
                    .build();
        }
        // Nếu chưa khóa sổ (DRAFT), tính toán động theo dữ liệu chấm công
        var records = generateMonthlyPayroll(month, year, tenantId, visibleUserIds);
        long totalFund = records.stream().mapToLong(r -> r.getFinalSalary() != null ? r.getFinalSalary() : 0L).sum();
        long totalPenalty = records.stream().mapToLong(r -> r.getPenaltyAmount() != null ? r.getPenaltyAmount() : 0L).sum();
        return com.attendance.dto.PayrollPeriodResponseDTO.builder()
                .month(month)
                .year(year)
                .status("DRAFT")
                .totalEmployees(records.size())
                .totalFund(totalFund)
                .totalPenalty(totalPenalty)
                .lockedByName(null)
                .lockedAt(null)
                .records(records)
                .build();
    }

    @org.springframework.transaction.annotation.Transactional
    public com.attendance.dto.PayrollPeriodResponseDTO lockPayrollPeriod(int month, int year, Long tenantId, com.attendance.model.User lockedBy) {
        var periodOpt = payrollPeriodRepository.findByTenantIdAndMonthAndYear(tenantId, month, year);
        if (periodOpt.isPresent() && "LOCKED".equalsIgnoreCase(periodOpt.get().getStatus())) {
            throw new com.attendance.exception.AppException(com.attendance.exception.ErrorCode.INVALID_REQUEST, "Kỳ lương này đã được khóa sổ từ trước!");
        }
        // 1. Tính toán bảng lương toàn bộ nhân viên thuộc tenant
        var allTenantUserIds = userRepository.findByTenantId(tenantId).stream().map(com.attendance.model.User::getId).toList();
        var records = generateMonthlyPayroll(month, year, tenantId, allTenantUserIds);
        long totalFund = records.stream().mapToLong(r -> r.getFinalSalary() != null ? r.getFinalSalary() : 0L).sum();
        long totalPenalty = records.stream().mapToLong(r -> r.getPenaltyAmount() != null ? r.getPenaltyAmount() : 0L).sum();

        com.attendance.model.PayrollPeriod period = periodOpt.orElseGet(() -> com.attendance.model.PayrollPeriod.builder()
                .tenantId(tenantId)
                .month(month)
                .year(year)
                .build());
        period.setStatus("LOCKED");
        period.setTotalEmployees(records.size());
        period.setTotalFund(totalFund);
        period.setTotalPenalty(totalPenalty);
        period.setLockedByUserId(lockedBy.getId());
        period.setLockedByName(lockedBy.getFullName());
        period.setLockedAt(java.time.LocalDateTime.now());
        var savedPeriod = payrollPeriodRepository.save(period);

        // 2. Chụp ảnh bất biến (Snapshots) cho từng nhân viên
        for (var r : records) {
            var u = userRepository.findById(r.getUserId()).orElse(null);
            if (u != null) {
                var snapshot = com.attendance.model.PayrollSnapshot.builder()
                        .period(savedPeriod)
                        .tenantId(tenantId)
                        .user(u)
                        .employeeCode(r.getEmployeeCode() != null ? r.getEmployeeCode() : "")
                        .fullName(r.getFullName())
                        .department(r.getDepartment())
                        .baseSalary(r.getBaseSalary())
                        .standardDays(r.getStandardDays())
                        .paidDays(r.getPaidDays())
                        .lateDays(r.getLateDays())
                        .earlyLeaveDays(r.getEarlyLeaveDays())
                        .absentDays(r.getAbsentDays())
                        .totalOtHours(r.getTotalOtHours())
                        .otSalary(r.getOtSalary())
                        .dailyRate(r.getDailyRate())
                        .penaltyAmount(r.getPenaltyAmount())
                        .actualSalary(r.getActualSalary())
                        .finalSalary(r.getFinalSalary())
                        .build();
                payrollSnapshotRepository.save(snapshot);
            }
        }

        return com.attendance.dto.PayrollPeriodResponseDTO.builder()
                .month(month)
                .year(year)
                .status("LOCKED")
                .totalEmployees(savedPeriod.getTotalEmployees())
                .totalFund(savedPeriod.getTotalFund())
                .totalPenalty(savedPeriod.getTotalPenalty())
                .lockedByName(savedPeriod.getLockedByName())
                .lockedAt(savedPeriod.getLockedAt())
                .records(records)
                .build();
    }
}
