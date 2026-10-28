package com.attendance.module.payroll.repository;

import com.attendance.module.payroll.model.DisbursementItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DisbursementItemRepository extends JpaRepository<DisbursementItem, Long> {

    List<DisbursementItem> findByOrderId(Long orderId);

    Optional<DisbursementItem> findByObligationId(Long obligationId);
}
