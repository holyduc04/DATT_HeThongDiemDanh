package com.attendance.dto;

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
    
    // Thống kê ngày công
    private int standardDays; // Ngày công chuẩn trong tháng (mặc định 22)
    private double paidDays; // Ngày tính lương (Đi làm + Đi muộn + Có phép)
    private int lateDays; // Số lần đi muộn / quên check-out
    private int earlyLeaveDays; // Số lần về sớm
    private int absentDays; // Số lần vắng mặt không phép
    
    // Thống kê tăng ca (Overtime)
    private double totalOtHours; // Tổng số giờ tăng ca trong tháng
    private Long otSalary; // Tiền lương tăng ca
    
    // Tiền tệ
    private Long dailyRate;
    private Long penaltyAmount; // Tổng tiền phạt
    private Long actualSalary; // Lương trước phạt (lương công + lương OT)
    private Long finalSalary; // Lương thực nhận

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
