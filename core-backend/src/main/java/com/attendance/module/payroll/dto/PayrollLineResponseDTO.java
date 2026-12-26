package com.attendance.module.payroll.dto;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.model.PayrollRevision;

import com.attendance.module.payroll.model.PayrollLine;

import java.math.BigDecimal;

/** A scoped payroll row with the employee display name attached by the server. */
public record PayrollLineResponseDTO(
        Long id, Long payrollRevisionId, Long userId, String fullName,
        BigDecimal baseSalary, BigDecimal allowance, BigDecimal otSalary,
        BigDecimal deductions, BigDecimal advanceAmount, BigDecimal netSalary, BigDecimal insuranceBasis,
        BigDecimal employeeInsurance, BigDecimal employerInsurance, String currency,
        Long salaryVersionId, Long allowanceRuleId, String allowanceNote, Long branchWageRuleId,
        Long insuranceEnrollmentId, Long insuranceDeclarationId,
        Long assignmentVersionId, Long insuranceRuleId) {

    public static PayrollLineResponseDTO from(PayrollLine line, String fullName) {
        String note = line.getAllowanceNote();
        if ((note == null || note.isBlank()) && line.getAllowanceRuleId() == null
                && (line.getAllowance() == null || line.getAllowance().signum() == 0)) {
            note = "Không áp dụng";
        }
        return new PayrollLineResponseDTO(line.getId(), line.getPayrollRevisionId(),
                line.getUserId(), fullName, line.getBaseSalary(), line.getAllowance(),
                line.getOtSalary(), line.getDeductions(), line.getAdvanceAmount(), line.getNetSalary(),
                line.getInsuranceBasis(), line.getEmployeeInsurance(),
                line.getEmployerInsurance(), line.getCurrency(), line.getSalaryVersionId(),
                line.getAllowanceRuleId(), note, line.getBranchWageRuleId(),
                line.getInsuranceEnrollmentId(), line.getInsuranceDeclarationId(),
                line.getAssignmentVersionId(), line.getInsuranceRuleId());
    }
}
