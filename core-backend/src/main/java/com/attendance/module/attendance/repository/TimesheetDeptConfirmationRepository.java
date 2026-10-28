package com.attendance.module.attendance.repository;

import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetDeptConfirmationRepository extends JpaRepository<TimesheetDeptConfirmation, Long> {

    Optional<TimesheetDeptConfirmation> findByPeriodIdAndRevisionNumberAndDepartmentId(Long periodId, Integer revisionNumber, Long departmentId);

    List<TimesheetDeptConfirmation> findByPeriodIdAndRevisionNumber(Long periodId, Integer revisionNumber);
}
