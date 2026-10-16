package com.attendance.repository;

import com.attendance.model.DisbursementItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DisbursementItemRepository extends JpaRepository<DisbursementItem, Long> {

    List<DisbursementItem> findByTenantIdAndOrderId(Long tenantId, Long orderId);

    Optional<DisbursementItem> findByTenantIdAndObligationId(Long tenantId, Long obligationId);
}
