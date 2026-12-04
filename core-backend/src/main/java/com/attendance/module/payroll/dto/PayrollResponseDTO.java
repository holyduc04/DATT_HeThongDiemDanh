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
    
    private java.math.BigDecimal baseSalary;
    private java.math.BigDecimal insuranceSalary; // Lương làm căn cứ đóng BHXH
    private java.math.BigDecimal responsibilityAllowance; // Phụ cấp trách nhiệm
    private java.math.BigDecimal otherAllowance; // Phụ cấp khác (xăng xe, ăn ca...)
    private java.math.BigDecimal totalIncome; // Tổng thu nhập định mức = Lương CB + Phụ cấp trách nhiệm
    
    // Thống kê ngày công
    private int standardDays; // Ngày công chuẩn trong tháng (26 ngày)
    private double paidDays; // Ngày tính lương (Đi làm + Đi muộn + Có phép)
    private int sundayWorkDays; // Số ngày công làm việc vào Chủ nhật
    private java.math.BigDecimal sundaySalary; // Tiền lương làm việc ngày Chủ nhật
    private int lateDays; // Số lần đi muộn / quên check-out
    private int earlyLeaveDays; // Số lần về sớm
    private int absentDays; // Số lần vắng mặt không phép
    
    // Thống kê tăng ca (Overtime)
    private double totalOtHours; // Tổng số giờ tăng ca trong tháng
    private java.math.BigDecimal otSalary; // Tiền lương tăng ca
    
    // Tiền tệ & Giảm trừ
    private java.math.BigDecimal dailyRate;
    private java.math.BigDecimal penaltyAmount; // Tổng tiền phạt đi muộn/về sớm
    private java.math.BigDecimal advanceAmount; // Số tiền đã tạm ứng trong tháng
    private java.math.BigDecimal insuranceDeduction; // Tiền khấu trừ BHXH (10.5% lương đóng BHXH)
    private java.math.BigDecimal actualSalary; // Tổng thu nhập / Tổng lương tháng trước khấu trừ
    private java.math.BigDecimal finalSalary; // Preserve historical revision precision when reporting.

    public static class PayrollResponseDTOBuilder {
        private java.math.BigDecimal baseSalary;
        public PayrollResponseDTOBuilder baseSalary(java.math.BigDecimal value) { this.baseSalary = value; return this; }
        public PayrollResponseDTOBuilder baseSalary(Long value) { this.baseSalary = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal insuranceSalary;
        public PayrollResponseDTOBuilder insuranceSalary(java.math.BigDecimal value) { this.insuranceSalary = value; return this; }
        public PayrollResponseDTOBuilder insuranceSalary(Long value) { this.insuranceSalary = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal responsibilityAllowance;
        public PayrollResponseDTOBuilder responsibilityAllowance(java.math.BigDecimal value) { this.responsibilityAllowance = value; return this; }
        public PayrollResponseDTOBuilder responsibilityAllowance(Long value) { this.responsibilityAllowance = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal otherAllowance;
        public PayrollResponseDTOBuilder otherAllowance(java.math.BigDecimal value) { this.otherAllowance = value; return this; }
        public PayrollResponseDTOBuilder otherAllowance(Long value) { this.otherAllowance = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal totalIncome;
        public PayrollResponseDTOBuilder totalIncome(java.math.BigDecimal value) { this.totalIncome = value; return this; }
        public PayrollResponseDTOBuilder totalIncome(Long value) { this.totalIncome = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal sundaySalary;
        public PayrollResponseDTOBuilder sundaySalary(java.math.BigDecimal value) { this.sundaySalary = value; return this; }
        public PayrollResponseDTOBuilder sundaySalary(Long value) { this.sundaySalary = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal otSalary;
        public PayrollResponseDTOBuilder otSalary(java.math.BigDecimal value) { this.otSalary = value; return this; }
        public PayrollResponseDTOBuilder otSalary(Long value) { this.otSalary = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal dailyRate;
        public PayrollResponseDTOBuilder dailyRate(java.math.BigDecimal value) { this.dailyRate = value; return this; }
        public PayrollResponseDTOBuilder dailyRate(Long value) { this.dailyRate = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal penaltyAmount;
        public PayrollResponseDTOBuilder penaltyAmount(java.math.BigDecimal value) { this.penaltyAmount = value; return this; }
        public PayrollResponseDTOBuilder penaltyAmount(Long value) { this.penaltyAmount = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal advanceAmount;
        public PayrollResponseDTOBuilder advanceAmount(java.math.BigDecimal value) { this.advanceAmount = value; return this; }
        public PayrollResponseDTOBuilder advanceAmount(Long value) { this.advanceAmount = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal insuranceDeduction;
        public PayrollResponseDTOBuilder insuranceDeduction(java.math.BigDecimal value) { this.insuranceDeduction = value; return this; }
        public PayrollResponseDTOBuilder insuranceDeduction(Long value) { this.insuranceDeduction = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal actualSalary;
        public PayrollResponseDTOBuilder actualSalary(java.math.BigDecimal value) { this.actualSalary = value; return this; }
        public PayrollResponseDTOBuilder actualSalary(Long value) { this.actualSalary = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
        private java.math.BigDecimal finalSalary;
        public PayrollResponseDTOBuilder finalSalary(java.math.BigDecimal value) { this.finalSalary = value; return this; }
        public PayrollResponseDTOBuilder finalSalary(Long value) { this.finalSalary = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
    }

    // Constructor tương thích ngược
    public PayrollResponseDTO(Long userId, String employeeCode, String fullName, String department,
                              Long baseSalary, int standardDays, double paidDays, int lateDays,
                              int earlyLeaveDays, int absentDays, Long dailyRate, Long penaltyAmount,
                              Long actualSalary, Long finalSalary) {
        this.userId = userId;
        this.employeeCode = employeeCode;
        this.fullName = fullName;
        this.department = department;
        this.baseSalary = baseSalary == null ? null : java.math.BigDecimal.valueOf(baseSalary);
        this.standardDays = standardDays;
        this.paidDays = paidDays;
        this.lateDays = lateDays;
        this.earlyLeaveDays = earlyLeaveDays;
        this.absentDays = absentDays;
        this.totalOtHours = 0.0;
        this.otSalary = java.math.BigDecimal.ZERO;
        this.dailyRate = dailyRate == null ? null : java.math.BigDecimal.valueOf(dailyRate);
        this.penaltyAmount = penaltyAmount == null ? null : java.math.BigDecimal.valueOf(penaltyAmount);
        this.actualSalary = actualSalary == null ? null : java.math.BigDecimal.valueOf(actualSalary);
        this.finalSalary = finalSalary == null ? null : java.math.BigDecimal.valueOf(finalSalary);
    }
}
