package com.attendance.repository;

import com.attendance.model.PayrollRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRunRepository extends JpaRepository<PayrollRun, Long> {

    Optional<PayrollRun> findByTenantIdAndTimesheetPeriodIdAndRunTypeAndRunNo(
            Long tenantId, Long timesheetPeriodId, String runType, Integer runNo);

    Optional<PayrollRun> findByTenantIdAndId(Long tenantId, Long id);

    List<PayrollRun> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
