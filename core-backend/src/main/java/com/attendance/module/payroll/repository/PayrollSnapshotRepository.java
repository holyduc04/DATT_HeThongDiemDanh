package com.attendance.module.payroll.repository;

import com.attendance.module.auth.model.User;

import com.attendance.module.payroll.model.PayrollSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface PayrollSnapshotRepository extends JpaRepository<PayrollSnapshot, Long> {
    List<PayrollSnapshot> findByPeriodId(Long periodId);
    List<PayrollSnapshot> findByPeriodIdAndUserIdIn(Long periodId, Collection<Long> userIds);
}
