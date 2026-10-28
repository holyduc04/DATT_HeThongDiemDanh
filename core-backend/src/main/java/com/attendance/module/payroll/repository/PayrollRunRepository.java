package com.attendance.module.payroll.repository;

import com.attendance.module.attendance.model.TimesheetPeriod;

import com.attendance.module.payroll.model.PayrollRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRunRepository extends JpaRepository<PayrollRun, Long> {

    Optional<PayrollRun> findByTimesheetPeriodIdAndRunTypeAndRunNo(Long timesheetPeriodId, String runType, Integer runNo);


    List<PayrollRun> findAllByOrderByCreatedAtDesc();
    List<PayrollRun> findByTimesheetPeriodIdOrderByCreatedAtDesc(Long timesheetPeriodId);
}
