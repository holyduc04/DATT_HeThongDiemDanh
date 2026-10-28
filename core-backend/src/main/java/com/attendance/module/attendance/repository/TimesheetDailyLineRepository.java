package com.attendance.module.attendance.repository;

import com.attendance.module.attendance.model.TimesheetDailyLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TimesheetDailyLineRepository extends JpaRepository<TimesheetDailyLine, Long> {
    List<TimesheetDailyLine> findByPeriodIdAndRevisionNumber(Long periodId, Integer revisionNumber);
}
