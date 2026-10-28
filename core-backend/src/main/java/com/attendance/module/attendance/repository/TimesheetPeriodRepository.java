package com.attendance.module.attendance.repository;

import com.attendance.module.attendance.model.TimesheetPeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimesheetPeriodRepository extends JpaRepository<TimesheetPeriod, Long> {

    Optional<TimesheetPeriod> findByMonthAndYear(Integer month, Integer year);


    List<TimesheetPeriod> findAllByOrderByYearDescMonthDesc();
}
