package com.attendance.module.payroll.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayrollResponseDTO {
    private Long userId;
    private String employeeCode;
    private String fullName;
    private String department;
    
    private Long baseSalary;
    private Long insuranceSalary; // Lương làm căn cứ đóng BHXH
    private Long responsibilityAllowance; // Phụ cấp trách nhiệm
    private Long otherAllowance; // Phụ cấp khác (xăng xe, ăn ca...)
    private Long totalIncome; // Tổng thu nhập định mức = Lương CB + Phụ cấp trách nhiệm
    
    // Thống kê ngày công
    private int standardDays; // Ngày công chuẩn trong tháng (26 ngày)
    private double paidDays; // Ngày tính lương (Đi làm + Đi muộn + Có phép)
    private int sundayWorkDays; // Số ngày công làm việc vào Chủ nhật
    private Long sundaySalary; // Tiền lương làm việc ngày Chủ nhật
    private int lateDays; // Số lần đi muộn / quên check-out
    private int earlyLeaveDays; // Số lần về sớm
    private int absentDays; // Số lần vắng mặt không phép
    
    // Thống kê tăng ca (Overtime)
    private double totalOtHours; // Tổng số giờ tăng ca trong tháng
    private Long otSalary; // Tiền lương tăng ca
    
    // Tiền tệ & Giảm trừ
    private Long dailyRate;
    private Long penaltyAmount; // Tổng tiền phạt đi muộn/về sớm
    private Long advanceAmount; // Số tiền đã tạm ứng trong tháng
    private Long insuranceDeduction; // Tiền khấu trừ BHXH (10.5% lương đóng BHXH)
    private Long actualSalary; // Tổng thu nhập / Tổng lương tháng trước khấu trừ
    private Long finalSalary; // Thực lĩnh (Lương tháng - Tạm ứng - Khấu trừ 10.5% - Phạt)

    // Constructor tương thích ngược
    public PayrollResponseDTO(Long userId, String employeeCode, String fullName, String department,
                              Long baseSalary, int standardDays, double paidDays, int lateDays,
                              int earlyLeaveDays, int absentDays, Long dailyRate, Long penaltyAmount,
                              Long actualSalary, Long finalSalary) {
        this.userId = userId;
        this.employeeCode = employeeCode;
        this.fullName = fullName;
        this.department = department;
        this.baseSalary = baseSalary;
        this.standardDays = standardDays;
        this.paidDays = paidDays;
        this.lateDays = lateDays;
        this.earlyLeaveDays = earlyLeaveDays;
        this.absentDays = absentDays;
        this.totalOtHours = 0.0;
        this.otSalary = 0L;
        this.dailyRate = dailyRate;
        this.penaltyAmount = penaltyAmount;
        this.actualSalary = actualSalary;
        this.finalSalary = finalSalary;
    }
}
