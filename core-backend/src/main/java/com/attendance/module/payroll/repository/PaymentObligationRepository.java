package com.attendance.module.payroll.repository;

import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;

import com.attendance.module.payroll.model.PaymentObligation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentObligationRepository extends JpaRepository<PaymentObligation, Long> {

    List<PaymentObligation> findByPayrollRevisionId(Long payrollRevisionId);

    Optional<PaymentObligation> findByPayrollLineIdAndPayrollRevisionId(Long payrollLineId, Long payrollRevisionId);

    List<PaymentObligation> findByStatus(String status);
}
