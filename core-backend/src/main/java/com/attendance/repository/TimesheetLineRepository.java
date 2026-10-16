package com.attendance.repository;

import com.attendance.model.TimesheetLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetLineRepository extends JpaRepository<TimesheetLine, Long> {

    List<TimesheetLine> findByTenantIdAndPeriodIdAndRevisionNumber(
            Long tenantId, Long periodId, Integer revisionNumber);

    Optional<TimesheetLine> findByTenantIdAndPeriodIdAndRevisionNumberAndUserId(
            Long tenantId, Long periodId, Integer revisionNumber, Long userId);
}
