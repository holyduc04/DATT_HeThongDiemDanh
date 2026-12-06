package com.attendance.module.system.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.payroll.dto.PayrollResponseDTO;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Service dedicated to rendering and formatting Excel reports using Apache POI.
 * Encapsulates all document generation logic, cell styling, and binary streaming.
 */
@Service
public class ExcelExportService {

    public ByteArrayInputStream exportAttendanceReport(List<Attendance> records) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            // Header Style
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            // Late / Absent Style (Red bold)
            CellStyle lateStyle = workbook.createCellStyle();
            Font lateFont = workbook.createFont();
            lateFont.setColor(IndexedColors.RED.getIndex());
            lateFont.setBold(true);
            lateStyle.setFont(lateFont);

            // On-time Style (Green bold)
            CellStyle onTimeStyle = workbook.createCellStyle();
            Font onTimeFont = workbook.createFont();
            onTimeFont.setColor(IndexedColors.GREEN.getIndex());
            onTimeFont.setBold(true);
            onTimeStyle.setFont(onTimeFont);

            SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss");

            // Grouping by department
            Map<String, List<Attendance>> groupedByDept = records.stream()
                    .collect(Collectors.groupingBy(a -> (a.getUser() != null && a.getUser().getDepartment() != null
                            && !a.getUser().getDepartment().isEmpty())
                                    ? a.getUser().getDepartment()
                                    : "Chưa xếp phòng"));

            // SHEET 1: Summary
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

            for (int i = 0; i < sumColumns.length; i++) {
                summarySheet.autoSizeColumn(i);
            }

            // SHEET 2+: Details per department
            String[] columns = { "Ngày", "Mã NV", "Họ Tên", "Phòng Ban", "Giờ Vào", "Giờ Ra", "Tổng Giờ", "Trạng Thái" };

            for (Map.Entry<String, List<Attendance>> entry : groupedByDept.entrySet()) {
                String deptName = entry.getKey();
                List<Attendance> deptRecords = entry.getValue();

                String safeSheetName = deptName.replaceAll("[/?*\\[\\]\\\\]", "_");
                if (safeSheetName.length() > 30) {
                    safeSheetName = safeSheetName.substring(0, 27) + "...";
                }

                Sheet sheet = workbook.createSheet(safeSheetName);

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
                    row.createCell(4).setCellValue(log.getCheckInTime() != null ? timeFormat.format(log.getCheckInTime()) : "-");
                    row.createCell(5).setCellValue(log.getCheckOutTime() != null ? timeFormat.format(log.getCheckOutTime()) : "-");

                    String totalHours = "--";
                    if (log.getWorkedMinutes() != null && log.getWorkedMinutes() > 0) {
                        int minutes = log.getWorkedMinutes();
                        totalHours = (minutes / 60) + "h " + (minutes % 60) + "m";
                    } else if (log.getCheckInTime() != null && log.getCheckOutTime() != null) {
                        long diffInMillies = Math.abs(log.getCheckOutTime().getTime() - log.getCheckInTime().getTime());
                        long diffMinutes = diffInMillies / (60 * 1000);
                        totalHours = (diffMinutes / 60) + "h " + (diffMinutes % 60) + "m";
                    }
                    row.createCell(6).setCellValue(totalHours);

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
                Cell c4 = row.createCell(4); c4.setCellValue(dto.getBaseSalary() != null ? dto.getBaseSalary().doubleValue() : 0); c4.setCellStyle(rowStyle);
                Cell c5 = row.createCell(5); c5.setCellValue(dto.getInsuranceSalary() != null ? dto.getInsuranceSalary().doubleValue() : 0); c5.setCellStyle(rowStyle);
                Cell c6 = row.createCell(6); c6.setCellValue(dto.getResponsibilityAllowance() != null ? dto.getResponsibilityAllowance().doubleValue() : 0); c6.setCellStyle(rowStyle);
                Cell c7 = row.createCell(7); c7.setCellValue(dto.getOtherAllowance() != null ? dto.getOtherAllowance().doubleValue() : 0); c7.setCellStyle(rowStyle);
                Cell c8 = row.createCell(8); c8.setCellValue(dto.getSundaySalary() != null ? dto.getSundaySalary().doubleValue() : 0); c8.setCellStyle(rowStyle);
                Cell c9 = row.createCell(9); c9.setCellValue(dto.getOtSalary() != null ? dto.getOtSalary().doubleValue() : 0); c9.setCellStyle(rowStyle);
                Cell c10 = row.createCell(10); c10.setCellValue(dto.getTotalIncome() != null ? dto.getTotalIncome().doubleValue() : 0); c10.setCellStyle(rowStyle);
                Cell c11 = row.createCell(11); c11.setCellValue(dto.getPaidDays() + " / " + dto.getStandardDays()); c11.setCellStyle(rowStyle);
                Cell c12 = row.createCell(12); c12.setCellValue(dto.getActualSalary() != null ? dto.getActualSalary().doubleValue() : 0); c12.setCellStyle(rowStyle);
                Cell c13 = row.createCell(13); c13.setCellValue(dto.getAdvanceAmount() != null ? dto.getAdvanceAmount().doubleValue() : 0); c13.setCellStyle(rowStyle);
                Cell c14 = row.createCell(14); c14.setCellValue(dto.getInsuranceDeduction() != null ? dto.getInsuranceDeduction().doubleValue() : 0); c14.setCellStyle(rowStyle);
                Cell c15 = row.createCell(15); c15.setCellValue(dto.getPenaltyAmount() != null ? dto.getPenaltyAmount().doubleValue() : 0);
                c15.setCellStyle((dto.getPenaltyAmount() != null && dto.getPenaltyAmount().signum() > 0) ? penaltyStyle : rowStyle);
                Cell c16 = row.createCell(16); c16.setCellValue(dto.getFinalSalary() != null ? dto.getFinalSalary().doubleValue() : 0);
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
}
