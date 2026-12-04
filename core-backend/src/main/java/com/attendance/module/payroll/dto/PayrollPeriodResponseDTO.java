package com.attendance.module.payroll.dto;

import com.attendance.module.payroll.model.PayrollPeriod;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayrollPeriodResponseDTO {
    private Long id;
    private Integer month;
    private Integer year;
    private String status; // DRAFT hoặc LOCKED
    private Integer totalEmployees;
    private java.math.BigDecimal totalFund;

    public static class PayrollPeriodResponseDTOBuilder {
        private java.math.BigDecimal totalFund;
        public PayrollPeriodResponseDTOBuilder totalFund(java.math.BigDecimal value) { this.totalFund = value; return this; }
        public PayrollPeriodResponseDTOBuilder totalFund(Long value) { this.totalFund = value == null ? null : java.math.BigDecimal.valueOf(value); return this; }
    }
    private Long totalPenalty;
    private String lockedByName;
    private LocalDateTime lockedAt;
    private List<PayrollResponseDTO> records;
}
