package com.attendance.module.leave.repository;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.module.leave.model.CalendarException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface CalendarExceptionRepository extends JpaRepository<CalendarException, Long> {

    List<CalendarException> findAllByOrderByStartDateAsc();

    List<CalendarException> findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType dayType);

    List<CalendarException> findByDayTypeInOrderByStartDateAsc(Collection<CalendarExceptionDayType> dayTypes);

    List<CalendarException> findByDayTypeAndStatusOrderByStartDateAsc(
            CalendarExceptionDayType dayType,
            AccountStatus status
    );

    List<CalendarException> findBySourcePolicyId(Long sourcePolicyId);

    List<CalendarException> findBySourcePolicyIdAndDayType(
            Long sourcePolicyId,
            CalendarExceptionDayType dayType
    );

    List<CalendarException> findBySourcePolicyIdAndDayTypeInOrderByStartDateAsc(
            Long sourcePolicyId,
            Collection<CalendarExceptionDayType> dayTypes
    );

    void deleteBySourcePolicyIdAndDayType(
            Long sourcePolicyId,
            CalendarExceptionDayType dayType
    );

    void deleteBySourcePolicyIdAndDayTypeIn(
            Long sourcePolicyId,
            Collection<CalendarExceptionDayType> dayTypes
    );

    @Query("SELECT c FROM CalendarException c "
            + "WHERE c.status = com.attendance.enums.AccountStatus.ACTIVE "
            + "AND c.dayType IN :dayTypes "
            + "AND :date BETWEEN c.startDate AND c.endDate "
            + "ORDER BY c.id ASC")
    List<CalendarException> findActiveOverridesOnDate(
            @Param("dayTypes") Collection<CalendarExceptionDayType> dayTypes,
            @Param("date") LocalDate date
    );
}
