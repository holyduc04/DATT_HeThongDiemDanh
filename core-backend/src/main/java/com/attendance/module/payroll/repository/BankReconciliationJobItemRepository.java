package com.attendance.module.payroll.repository;

import com.attendance.module.payroll.model.BankReconciliationJobItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BankReconciliationJobItemRepository extends JpaRepository<BankReconciliationJobItem, Long> {
    List<BankReconciliationJobItem> findByJobIdOrderByItemIndexAsc(Long jobId);
}
