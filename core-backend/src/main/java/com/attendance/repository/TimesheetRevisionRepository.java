package com.attendance.repository;

import com.attendance.model.TimesheetRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetRevisionRepository extends JpaRepository<TimesheetRevision, Long> {

    Optional<TimesheetRevision> findByTenantIdAndPeriodIdAndRevisionNumber(Long tenantId, Long periodId, Integer revisionNumber);

    List<TimesheetRevision> findByTenantIdAndPeriodIdOrderByRevisionNumberDesc(Long tenantId, Long periodId);
}
