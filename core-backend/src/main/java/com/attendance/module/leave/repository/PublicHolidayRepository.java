package com.attendance.module.leave.repository;

import com.attendance.module.leave.model.PublicHoliday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface PublicHolidayRepository extends JpaRepository<PublicHoliday, Long> {

    List<PublicHoliday> findByStatusOrderByStartDateAsc(String status);

    List<PublicHoliday> findAllByOrderByStartDateAsc();

    @Query("SELECT h FROM PublicHoliday h WHERE h.status = 'ACTIVE' AND :date BETWEEN h.startDate AND h.endDate")
    List<PublicHoliday> findHolidaysOnDate(@Param("date") LocalDate date);

    @Query("SELECT h FROM PublicHoliday h WHERE h.status = 'ACTIVE' AND ((h.startDate BETWEEN :start AND :end) OR (h.endDate BETWEEN :start AND :end))")
    List<PublicHoliday> findHolidaysInRange(@Param("start") LocalDate start, @Param("end") LocalDate end);

    List<PublicHoliday> findBySourcePolicyId(Long sourcePolicyId);

    void deleteBySourcePolicyId(Long sourcePolicyId);
}
