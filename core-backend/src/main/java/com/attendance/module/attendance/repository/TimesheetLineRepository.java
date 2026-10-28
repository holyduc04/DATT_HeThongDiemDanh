package com.attendance.module.attendance.repository;

import com.attendance.module.attendance.model.TimesheetLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetLineRepository extends JpaRepository<TimesheetLine, Long> {

    List<TimesheetLine> findByPeriodIdAndRevisionNumber(Long periodId, Integer revisionNumber);

    Optional<TimesheetLine> findByPeriodIdAndRevisionNumberAndUserId(Long periodId, Integer revisionNumber, Long userId);
}
