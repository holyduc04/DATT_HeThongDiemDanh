package com.attendance.repository;

import com.attendance.model.PayrollSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface PayrollSnapshotRepository extends JpaRepository<PayrollSnapshot, Long> {
    List<PayrollSnapshot> findByPeriodId(Long periodId);
    List<PayrollSnapshot> findByPeriodIdAndUserIdIn(Long periodId, Collection<Long> userIds);
    List<PayrollSnapshot> findByTenantIdAndPeriodId(Long tenantId, Long periodId);
}
