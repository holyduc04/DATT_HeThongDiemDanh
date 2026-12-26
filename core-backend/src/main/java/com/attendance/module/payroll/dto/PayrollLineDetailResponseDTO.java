package com.attendance.module.payroll.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Full payslip breakdown for a single payroll line in a payroll revision. */
public record PayrollLineDetailResponseDTO(
        Long id,
        Long payrollRevisionId,
        Integer revisionNumber,
        String revisionState,
        Integer month,
        Integer year,
        LocalDate periodStartDate,
        LocalDate periodEndDate,
        Long userId,
        String employeeCode,
        String fullName,
        String email,
        String departmentName,
        String branchName,
        String jobTitle,
        BigDecimal contractBaseSalary,
        BigDecimal contractAllowance,
        String allowanceNote,
        BigDecimal baseSalary,
        BigDecimal allowance,
        BigDecimal otSalary,
        BigDecimal grossSalary,
        BigDecimal deductions,
        BigDecimal advanceAmount,
        BigDecimal insuranceBasis,
        BigDecimal employeeInsurance,
        BigDecimal employerInsurance,
        BigDecimal netSalary,
        String currency,
        Integer nominalWorkdays,
        BigDecimal standardHours,
        BigDecimal actualHours,
        BigDecimal paidHours,
        BigDecimal unpaidHours,
        Integer lateMinutes,
        Integer earlyMinutes,
        BigDecimal leaveDays,
        Integer unpaidLeaveWorkdays,
        BigDecimal otHours,
        List<DailyBreakdownItem> dailyBreakdown,
        List<OvertimeBreakdownItem> overtimeBreakdown
) {
    public record DailyBreakdownItem(
            LocalDate workDate,
            String checkInTime,
            String checkOutTime,
            String sourceStatus,
            BigDecimal standardHours,
            BigDecimal actualHours,
            BigDecimal paidHours,
            BigDecimal unpaidHours,
            Integer lateMinutes,
            Integer earlyMinutes,
            BigDecimal overtimeHours,
            BigDecimal paidFraction,
            BigDecimal earnedBaseSalary,
            BigDecimal earnedAllowance
    ) {}

    public record OvertimeBreakdownItem(
            LocalDate workDate,
            String dayType,
            String timeBand,
            Integer overtimeMinutes,
            BigDecimal overtimeHours,
            BigDecimal hourlyWage,
            BigDecimal multiplier,
            BigDecimal earnedAmount
    ) {}
}
