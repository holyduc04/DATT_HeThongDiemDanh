package com.attendance.module.attendance.repository;

import com.attendance.module.attendance.model.TimesheetRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetRevisionRepository extends JpaRepository<TimesheetRevision, Long> {

    Optional<TimesheetRevision> findByPeriodIdAndRevisionNumber(Long periodId, Integer revisionNumber);

    List<TimesheetRevision> findByPeriodIdOrderByRevisionNumberDesc(Long periodId);
}
