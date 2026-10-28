package com.attendance.module.payroll.repository;

import com.attendance.module.payroll.model.PayrollRevision;

import com.attendance.module.payroll.model.BankDisbursementOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface BankDisbursementOrderRepository extends JpaRepository<BankDisbursementOrder, Long> {

    Optional<BankDisbursementOrder> findByPeriodId(Long periodId);

    Optional<BankDisbursementOrder> findByOrderCode(String orderCode);

    Optional<BankDisbursementOrder> findByPayrollRevisionId(Long payrollRevisionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from BankDisbursementOrder o where o.id = :id")
    Optional<BankDisbursementOrder> findForUpdate(@Param("id") Long id);

}
