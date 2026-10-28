package com.attendance.module.payroll.repository;

import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.model.PayrollRevision;

import com.attendance.module.payroll.model.PayrollLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollLineRepository extends JpaRepository<PayrollLine, Long> {

    List<PayrollLine> findByPayrollRevisionId(Long payrollRevisionId);
    List<PayrollLine> findByPayrollRevisionIdAndUserIdIn(Long payrollRevisionId, java.util.Collection<Long> userIds);

    Optional<PayrollLine> findByPayrollRevisionIdAndUserId(Long payrollRevisionId, Long userId);
    long countByPayrollRevisionId(Long payrollRevisionId);
    long countByPayrollRevisionIdAndUserIdIn(Long payrollRevisionId, java.util.Collection<Long> userIds);
}
