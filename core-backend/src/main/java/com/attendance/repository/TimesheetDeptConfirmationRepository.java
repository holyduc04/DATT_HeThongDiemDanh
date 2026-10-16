package com.attendance.repository;

import com.attendance.model.TimesheetDeptConfirmation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetDeptConfirmationRepository extends JpaRepository<TimesheetDeptConfirmation, Long> {

    Optional<TimesheetDeptConfirmation> findByTenantIdAndPeriodIdAndRevisionNumberAndDepartmentId(
            Long tenantId, Long periodId, Integer revisionNumber, Long departmentId);

    List<TimesheetDeptConfirmation> findByTenantIdAndPeriodIdAndRevisionNumber(
            Long tenantId, Long periodId, Integer revisionNumber);
}
