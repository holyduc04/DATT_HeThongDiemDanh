package com.attendance.module.payroll.repository;

import com.attendance.module.payroll.model.BankReconciliationJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BankReconciliationJobRepository extends JpaRepository<BankReconciliationJob, Long> {
    List<BankReconciliationJob> findByOrderIdOrderByCreatedAtDesc(Long orderId);
}
