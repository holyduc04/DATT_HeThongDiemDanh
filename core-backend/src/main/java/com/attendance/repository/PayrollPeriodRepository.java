package com.attendance.repository;

import com.attendance.model.PayrollPeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PayrollPeriodRepository extends JpaRepository<PayrollPeriod, Long> {
    Optional<PayrollPeriod> findByTenantIdAndMonthAndYear(Long tenantId, Integer month, Integer year);
    Optional<PayrollPeriod> findByIdAndTenantId(Long id, Long tenantId);
}
