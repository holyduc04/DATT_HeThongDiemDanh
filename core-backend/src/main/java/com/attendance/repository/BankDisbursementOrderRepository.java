package com.attendance.repository;

import com.attendance.model.BankDisbursementOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BankDisbursementOrderRepository extends JpaRepository<BankDisbursementOrder, Long> {

    Optional<BankDisbursementOrder> findByTenantIdAndPeriodId(Long tenantId, Long periodId);

    Optional<BankDisbursementOrder> findByOrderCode(String orderCode);

    List<BankDisbursementOrder> findByTenantId(Long tenantId);
}
