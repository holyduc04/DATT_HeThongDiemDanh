package com.attendance.dto;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

@Data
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
    
    // Tiền tệ
    private Long dailyRate;
    private Long penaltyAmount; // Tổng tiền phạt
    private Long actualSalary; // Lương trước phạt
    private Long finalSalary; // Lương thực nhận
}
