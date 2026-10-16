package com.attendance.repository;

import com.attendance.model.PaymentObligation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentObligationRepository extends JpaRepository<PaymentObligation, Long> {

    List<PaymentObligation> findByTenantIdAndPayrollRevisionId(Long tenantId, Long payrollRevisionId);

    Optional<PaymentObligation> findByTenantIdAndPayrollLineIdAndPayrollRevisionId(
            Long tenantId, Long payrollLineId, Long payrollRevisionId);

    List<PaymentObligation> findByTenantIdAndStatus(Long tenantId, String status);
}
