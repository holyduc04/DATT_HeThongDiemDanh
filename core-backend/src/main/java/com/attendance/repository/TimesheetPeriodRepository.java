package com.attendance.repository;

import com.attendance.model.TimesheetPeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetPeriodRepository extends JpaRepository<TimesheetPeriod, Long> {

    Optional<TimesheetPeriod> findByTenantIdAndMonthAndYear(Long tenantId, Integer month, Integer year);

    Optional<TimesheetPeriod> findByTenantIdAndId(Long tenantId, Long id);

    List<TimesheetPeriod> findByTenantIdOrderByYearDescMonthDesc(Long tenantId);
}
