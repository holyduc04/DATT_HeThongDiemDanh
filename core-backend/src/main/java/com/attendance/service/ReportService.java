package com.attendance.service;

import com.attendance.model.Attendance;
import com.attendance.enums.AttendanceStatus;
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
import java.util.HashMap;
import java.util.stream.Collectors;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.time.DayOfWeek;
import java.time.LocalDate;
import com.attendance.repository.UserRepository;
import com.attendance.model.User;
import com.attendance.enums.UserRole;
import com.attendance.enums.AccountStatus;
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
    private final com.attendance.repository.SalaryAdvanceRepository salaryAdvanceRepository;
    private final CompensationPolicyService compensationPolicyService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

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
        if (usesRevisionPayroll(month, year)) {
            return revisionPayroll(month, year, visibleUserIds);
        }
        if (!usesRevisionPayroll(month, year)) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Kỳ lương lịch sử chưa có snapshot đã khóa; không thể tái tính từ chính sách hiện hành");
        }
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
                : userRepository.findByIdIn(visibleUserIds)).stream()
                .filter(u -> u.getStatus() != AccountStatus.INACTIVE
                        && UserRole.fromValue(u.getRole()) != UserRole.ADMIN)
                .collect(Collectors.toList());

        List<Attendance> monthlyAttendances = tenantId == null
                ? attendanceRepository.findByDateBetween(startDate, endDate)
                : attendanceRepository.findByDateBetweenAndUserIdIn(startDate, endDate, visibleUserIds);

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

        // Gom các khoản tạm ứng đã duyệt theo từng user trong kỳ tháng
        Map<Long, Long> advanceMap = new HashMap<>();
        Long effectiveTenantId = tenantId != null ? tenantId : 1L;
        List<Object[]> advanceRows = salaryAdvanceRepository.sumApprovedAmountGroupByUser(month, year);
        if (advanceRows != null) {
            for (Object[] row : advanceRows) {
                if (row[0] != null && row[1] != null) {
                    advanceMap.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
                }
            }
        }

        for (User u : users) {
            List<Attendance> records = attendanceByUser.getOrDefault(u.getId(), new ArrayList<>());

            double paidDays = 0;
            int sundayWorkDays = 0;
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

                // Tính toán công làm ngày Chủ nhật (nếu đi làm vào Chủ nhật)
                if (record.getDate() != null) {
                    LocalDate recDate = record.getDate().toLocalDate();
                    if (recDate.getDayOfWeek() == DayOfWeek.SUNDAY) {
                        sundayWorkDays++;
                    }
                }

                // Tính toán giờ làm thêm (OT) tích lũy trong tháng
                int standardMinutes = standardWorkHoursPerDay * 60;
                if (record.getTotalHours() != null && record.getTotalHours() > standardMinutes) {
                    totalOtMinutes += (record.getTotalHours() - standardMinutes);
                }
            }

            // --- CÔNG THỨC CHUẨN TỪ BẢNG LƯƠNG MẪU bl.xlsx ---
            CompensationPolicyService.Compensation compensation = compensationPolicyService.resolve(u, endLocalDate);
            Long baseSalary = compensation.baseSalary().longValueExact();
            Long insuranceSalary = compensation.insuranceBasis().longValueExact();
            Long responsibilityAllowance = compensation.allowance().longValueExact();
            Long otherAllowance = 0L;

            // 1. Tổng thu nhập định mức (Cột J = Cột D Lương CB + Cột F Phụ cấp trách nhiệm)
            Long totalIncome = baseSalary + responsibilityAllowance;

            // 2. Đơn giá công ngày (chuẩn 26 ngày công theo mẫu bl.xlsx)
            double dailyRateExact = (double) totalIncome / standardDays;
            Long dailyRate = Math.round(dailyRateExact);
            double hourlyRate = dailyRateExact / standardWorkHoursPerDay;

            // 3. Tiền công làm ngày Chủ nhật (Cột H: tính 200% đơn giá ngày công theo luật lao động)
            Long sundaySalary = Math.round(sundayWorkDays * dailyRateExact * 2.0);

            // 4. Tiền lương tăng ca (Cột I)
            double totalOtHours = Math.round((totalOtMinutes / 60.0) * 10.0) / 10.0;
            Long otSalary = Math.round(totalOtHours * hourlyRate * otMultiplier);

            // 5. Tổng lương tháng (Cột L: (Tổng thu nhập / 26) * Ngày công + Phụ cấp khác + Lương CN + Lương OT)
            Long baseEarnedSalary = Math.round(dailyRateExact * paidDays);
            Long actualSalary = baseEarnedSalary + otherAllowance + sundaySalary + otSalary;

            // Chỉ khấu trừ phần người lao động theo quy tắc có hiệu lực trong kỳ.
            Long insuranceDeduction = compensation.employeeInsurance().longValueExact();

            // 7. Tiền phạt vi phạm nội quy & Tạm ứng (Cột M)
            Long penaltyAmount = (lateDays + earlyLeaveDays) * penaltyPerIncident;
            Long advanceAmount = advanceMap.getOrDefault(u.getId(), 0L); // Khoản tạm ứng đã duyệt trong kỳ tháng

            // 8. Thực lĩnh sau tạm ứng, phần bảo hiểm người lao động và khoản phạt.
            Long finalSalary = Math.max(0L, actualSalary - advanceAmount - insuranceDeduction - penaltyAmount);

            PayrollResponseDTO dto = PayrollResponseDTO.builder()
                    .userId(u.getId())
                    .employeeCode(u.getEmployeeCode())
                    .fullName(u.getFullName())
                    .department(u.getDepartment())
                    .baseSalary(baseSalary)
                    .insuranceSalary(insuranceSalary)
                    .responsibilityAllowance(responsibilityAllowance)
                    .otherAllowance(otherAllowance)
                    .totalIncome(totalIncome)
                    .standardDays(standardDays)
                    .paidDays(paidDays)
                    .sundayWorkDays(sundayWorkDays)
                    .sundaySalary(sundaySalary)
                    .lateDays(lateDays)
                    .earlyLeaveDays(earlyLeaveDays)
                    .absentDays(absentDays)
                    .totalOtHours(totalOtHours)
                    .otSalary(otSalary)
                    .dailyRate(dailyRate)
                    .penaltyAmount(penaltyAmount)
                    .advanceAmount(advanceAmount)
                    .insuranceDeduction(insuranceDeduction)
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
            records = attendanceRepository.findByDateBetweenAndUserIdIn(startDate, endDate, visibleUserIds).stream()
                    .filter(a -> a.getUser() != null && department.equals(a.getUser().getDepartment()))
                    .toList();
        } else {
            records = attendanceRepository.findByDateBetweenAndUserIdIn(startDate, endDate, visibleUserIds);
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

            String[] columns = {
                "STT", "Mã NV", "Họ và tên", "Phòng ban", "Lương cơ bản", "Lương đóng BHXH",
                "PC Trách nhiệm", "Phụ cấp khác", "Lương Chủ nhật", "Lương Tăng ca",
                "Tổng thu nhập", "Ngày công", "Tổng lương tháng", "Tạm ứng",
                "Khấu trừ bảo hiểm NLĐ", "Tiền phạt", "Thực lĩnh"
            };

            // Tiêu đề bảng biểu
            Row titleRow = sheet.createRow(0);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue("BẢNG TÍNH - THANH TOÁN TIỀN LƯƠNG THÁNG " + month + "/" + year);
            CellStyle titleStyle = workbook.createCellStyle();
            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            titleStyle.setFont(titleFont);
            titleCell.setCellStyle(titleStyle);

            Row headerRow = sheet.createRow(2);
            for (int i = 0; i < columns.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columns[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowIdx = 3;
            int stt = 1;
            for (PayrollResponseDTO dto : payrollList) {
                Row row = sheet.createRow(rowIdx++);

                Cell c0 = row.createCell(0); c0.setCellValue(stt++); c0.setCellStyle(rowStyle);
                Cell c1 = row.createCell(1); c1.setCellValue(dto.getEmployeeCode() != null ? dto.getEmployeeCode() : ""); c1.setCellStyle(rowStyle);
                Cell c2 = row.createCell(2); c2.setCellValue(dto.getFullName() != null ? dto.getFullName() : ""); c2.setCellStyle(rowStyle);
                Cell c3 = row.createCell(3); c3.setCellValue(dto.getDepartment() != null ? dto.getDepartment() : ""); c3.setCellStyle(rowStyle);
                Cell c4 = row.createCell(4); c4.setCellValue(dto.getBaseSalary() != null ? dto.getBaseSalary() : 0L); c4.setCellStyle(rowStyle);
                Cell c5 = row.createCell(5); c5.setCellValue(dto.getInsuranceSalary() != null ? dto.getInsuranceSalary() : 0L); c5.setCellStyle(rowStyle);
                Cell c6 = row.createCell(6); c6.setCellValue(dto.getResponsibilityAllowance() != null ? dto.getResponsibilityAllowance() : 0L); c6.setCellStyle(rowStyle);
                Cell c7 = row.createCell(7); c7.setCellValue(dto.getOtherAllowance() != null ? dto.getOtherAllowance() : 0L); c7.setCellStyle(rowStyle);
                Cell c8 = row.createCell(8); c8.setCellValue(dto.getSundaySalary() != null ? dto.getSundaySalary() : 0L); c8.setCellStyle(rowStyle);
                Cell c9 = row.createCell(9); c9.setCellValue(dto.getOtSalary() != null ? dto.getOtSalary() : 0L); c9.setCellStyle(rowStyle);
                Cell c10 = row.createCell(10); c10.setCellValue(dto.getTotalIncome() != null ? dto.getTotalIncome() : 0L); c10.setCellStyle(rowStyle);
                Cell c11 = row.createCell(11); c11.setCellValue(dto.getPaidDays() + " / " + dto.getStandardDays()); c11.setCellStyle(rowStyle);
                Cell c12 = row.createCell(12); c12.setCellValue(dto.getActualSalary() != null ? dto.getActualSalary() : 0L); c12.setCellStyle(rowStyle);
                Cell c13 = row.createCell(13); c13.setCellValue(dto.getAdvanceAmount() != null ? dto.getAdvanceAmount() : 0L); c13.setCellStyle(rowStyle);
                Cell c14 = row.createCell(14); c14.setCellValue(dto.getInsuranceDeduction() != null ? dto.getInsuranceDeduction() : 0L); c14.setCellStyle(rowStyle);
                Cell c15 = row.createCell(15); c15.setCellValue(dto.getPenaltyAmount() != null ? dto.getPenaltyAmount() : 0L);
                c15.setCellStyle((dto.getPenaltyAmount() != null && dto.getPenaltyAmount() > 0) ? penaltyStyle : rowStyle);
                Cell c16 = row.createCell(16); c16.setCellValue(dto.getFinalSalary() != null ? dto.getFinalSalary() : 0L);
                c16.setCellStyle(salaryStyle);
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
        if (usesRevisionPayroll(month, year)) {
            List<PayrollResponseDTO> records = revisionPayroll(month, year, visibleUserIds);
            long total = records.stream().mapToLong(r -> r.getFinalSalary() == null ? 0 : r.getFinalSalary()).sum();
            String state = jdbc.queryForObject("""
                    SELECT r.state FROM payroll_revisions r
                    JOIN payroll_runs run ON run.id = r.run_id
                    JOIN timesheet_periods t ON t.id = run.timesheet_period_id
                    WHERE t.`year` = ? AND t.`month` = ? AND run.run_type = 'REGULAR'
                      AND r.state IN ('APPROVED', 'PAID')
                    ORDER BY r.revision_number DESC LIMIT 1
                    """, String.class, year, month);
            return com.attendance.dto.PayrollPeriodResponseDTO.builder()
                    .month(month).year(year).status(state)
                    .totalEmployees(records.size()).totalFund(total).totalPenalty(0L)
                    .records(records).build();
        }
        var periodOpt = payrollPeriodRepository.findByMonthAndYear(month, year);
        if (periodOpt.isPresent() && com.attendance.enums.PayrollPeriodStatus.LOCKED.matches(periodOpt.get().getStatus())) {
            var period = periodOpt.get();
            var snapshots = payrollSnapshotRepository.findByPeriodIdAndUserIdIn(period.getId(), visibleUserIds);
            var dtos = snapshots.stream().map(s -> com.attendance.dto.PayrollResponseDTO.builder()
                    .userId(s.getUser().getId())
                    .employeeCode(s.getEmployeeCode())
                    .fullName(s.getFullName())
                    .department(s.getDepartment())
                    .baseSalary(s.getBaseSalary())
                    .insuranceSalary(s.getInsuranceSalary())
                    .responsibilityAllowance(s.getResponsibilityAllowance())
                    .otherAllowance(s.getOtherAllowance())
                    .totalIncome(s.getTotalIncome())
                    .standardDays(s.getStandardDays())
                    .paidDays(s.getPaidDays())
                    .sundayWorkDays(0)
                    .sundaySalary(s.getSundaySalary())
                    .lateDays(s.getLateDays())
                    .earlyLeaveDays(s.getEarlyLeaveDays())
                    .absentDays(s.getAbsentDays())
                    .totalOtHours(s.getTotalOtHours())
                    .otSalary(s.getOtSalary())
                    .dailyRate(s.getDailyRate())
                    .penaltyAmount(s.getPenaltyAmount())
                    .advanceAmount(s.getAdvanceAmount())
                    .insuranceDeduction(s.getInsuranceDeduction())
                    .actualSalary(s.getActualSalary())
                    .finalSalary(s.getFinalSalary())
                    .build()).toList();
            return com.attendance.dto.PayrollPeriodResponseDTO.builder()
                    .id(period.getId())
                    .month(month)
                    .year(year)
                    .status(period.getStatus().value())
                    .totalEmployees(period.getTotalEmployees())
                    .totalFund(period.getTotalFund())
                    .totalPenalty(period.getTotalPenalty())
                    .lockedByName(period.getLockedByName())
                    .lockedAt(period.getLockedAt())
                    .records(dtos)
                    .build();
        }
        throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                "Kỳ lương lịch sử chưa có snapshot đã khóa; không thể tái tính từ chính sách hiện hành");
    }

    @org.springframework.transaction.annotation.Transactional
    public com.attendance.dto.PayrollPeriodResponseDTO lockPayrollPeriod(int month, int year, Long tenantId, com.attendance.model.User lockedBy) {
        if (usesRevisionPayroll(month, year)) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Kỳ lương mới phải được thẩm tra, phê duyệt và ký khóa qua workflow payroll revision");
        }
        var periodOpt = payrollPeriodRepository.findByMonthAndYear(month, year);
        if (periodOpt.isPresent() && com.attendance.enums.PayrollPeriodStatus.LOCKED.matches(periodOpt.get().getStatus())) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.INVALID_REQUEST, "Kỳ lương này đã được khóa sổ từ trước!");
        }
        if (!usesRevisionPayroll(month, year)) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Không thể khóa kỳ lịch sử chưa có snapshot; cần đối chiếu dữ liệu gốc ngoài hệ thống");
        }
        // 1. Tính toán bảng lương toàn bộ nhân viên thuộc tenant
        var allTenantUserIds = userRepository.findAll().stream().map(com.attendance.model.User::getId).toList();
        var records = generateMonthlyPayroll(month, year, tenantId, allTenantUserIds);
        long totalFund = records.stream().mapToLong(r -> r.getFinalSalary() != null ? r.getFinalSalary() : 0L).sum();
        long totalPenalty = records.stream().mapToLong(r -> r.getPenaltyAmount() != null ? r.getPenaltyAmount() : 0L).sum();

        com.attendance.model.PayrollPeriod period = periodOpt.orElseGet(() -> com.attendance.model.PayrollPeriod.builder()
                .month(month)
                .year(year)
                .build());
        period.setStatus(com.attendance.enums.PayrollPeriodStatus.LOCKED);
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
                        .user(u)
                        .employeeCode(r.getEmployeeCode() != null ? r.getEmployeeCode() : "")
                        .fullName(r.getFullName())
                        .department(r.getDepartment())
                        .baseSalary(r.getBaseSalary())
                        .insuranceSalary(r.getInsuranceSalary() != null ? r.getInsuranceSalary() : 0L)
                        .responsibilityAllowance(r.getResponsibilityAllowance() != null ? r.getResponsibilityAllowance() : 0L)
                        .otherAllowance(r.getOtherAllowance() != null ? r.getOtherAllowance() : 0L)
                        .sundaySalary(r.getSundaySalary() != null ? r.getSundaySalary() : 0L)
                        .totalIncome(r.getTotalIncome() != null ? r.getTotalIncome() : 0L)
                        .advanceAmount(r.getAdvanceAmount() != null ? r.getAdvanceAmount() : 0L)
                        .insuranceDeduction(r.getInsuranceDeduction() != null ? r.getInsuranceDeduction() : 0L)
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
                .id(savedPeriod.getId())
                .month(month)
                .year(year)
                .status(com.attendance.enums.PayrollPeriodStatus.LOCKED.value())
                .totalEmployees(savedPeriod.getTotalEmployees())
                .totalFund(savedPeriod.getTotalFund())
                .totalPenalty(savedPeriod.getTotalPenalty())
                .lockedByName(savedPeriod.getLockedByName())
                .lockedAt(savedPeriod.getLockedAt())
                .records(records)
                .build();
    }

    private boolean usesRevisionPayroll(int month, int year) {
        Date cutover = jdbc.queryForObject(
                "SELECT first_revision_period FROM payroll_revision_cutover WHERE id = 1", Date.class);
        return cutover != null && !LocalDate.of(year, month, 1).isBefore(cutover.toLocalDate());
    }

    private List<PayrollResponseDTO> revisionPayroll(int month, int year, Collection<Long> visibleUserIds) {
        List<Long> revisionIds = jdbc.queryForList("""
                SELECT r.id FROM payroll_revisions r
                JOIN payroll_runs run ON run.id = r.run_id
                JOIN timesheet_periods t ON t.id = run.timesheet_period_id
                WHERE t.`year` = ? AND t.`month` = ? AND run.run_type = 'REGULAR'
                  AND r.state IN ('APPROVED', 'PAID')
                ORDER BY r.revision_number DESC LIMIT 1
                """, Long.class, year, month);
        if (revisionIds.isEmpty()) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Kỳ này chưa có bảng lương được phê duyệt từ bảng công đã khóa");
        }
        if (visibleUserIds != null && visibleUserIds.isEmpty()) return List.of();
        String scopeSql = visibleUserIds == null ? "" : " AND l.user_id IN ("
                + String.join(",", java.util.Collections.nCopies(visibleUserIds.size(), "?")) + ")";
        List<Object> queryArgs = new ArrayList<>();
        queryArgs.add(revisionIds.get(0));
        if (visibleUserIds != null) queryArgs.addAll(visibleUserIds);
        return jdbc.query("""
                SELECT l.user_id, u.employee_code, u.full_name, u.department,
                       l.base_salary, l.allowance, l.insurance_basis, l.ot_salary,
                       l.deductions, l.employee_insurance, l.net_salary, l.advance_amount,
                       (SELECT COALESCE(SUM(s.paid_fraction), 0) FROM payroll_line_segments s
                         WHERE s.payroll_line_id = l.id) AS paid_days,
                       (SELECT MAX(tl.nominal_workdays) FROM timesheet_lines tl
                         JOIN payroll_runs run2 ON run2.timesheet_period_id = tl.period_id
                         JOIN payroll_revisions r2 ON r2.run_id = run2.id
                         WHERE r2.id = l.payroll_revision_id AND tl.user_id = l.user_id) AS nominal_days
                FROM payroll_lines l JOIN users u ON u.id = l.user_id
                WHERE l.payroll_revision_id = ?
                """ + scopeSql + " ORDER BY u.full_name", (rs, row) -> {
                    Long userId = rs.getLong(1);
                    long base = rs.getBigDecimal(5).longValue();
                    long allowance = rs.getBigDecimal(6).longValue();
                    long ot = rs.getBigDecimal(8).longValue();
                    return PayrollResponseDTO.builder()
                            .userId(userId).employeeCode(rs.getString(2)).fullName(rs.getString(3))
                            .department(rs.getString(4)).baseSalary(base)
                            .responsibilityAllowance(allowance).otherAllowance(0L)
                            .insuranceSalary(rs.getBigDecimal(7).longValue())
                            .totalIncome(base + allowance).standardDays(rs.getInt(14))
                            .paidDays(rs.getDouble(13)).sundaySalary(0L).otSalary(ot)
                            .totalOtHours(0).penaltyAmount(0L).advanceAmount(rs.getBigDecimal(12).longValue())
                            .insuranceDeduction(rs.getBigDecimal(10).longValue())
                            .actualSalary(base + allowance + ot)
                            .finalSalary(rs.getBigDecimal(11).longValue()).build();
                }, queryArgs.toArray());
    }
}
