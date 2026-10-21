package com.attendance.repository;

import com.attendance.model.PayrollLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollLineRepository extends JpaRepository<PayrollLine, Long> {

    List<PayrollLine> findByPayrollRevisionId(Long payrollRevisionId);

    Optional<PayrollLine> findByPayrollRevisionIdAndUserId(Long payrollRevisionId, Long userId);
}
