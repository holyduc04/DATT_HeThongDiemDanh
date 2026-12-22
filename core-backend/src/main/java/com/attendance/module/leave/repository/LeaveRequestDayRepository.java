package com.attendance.module.leave.repository;

import com.attendance.module.leave.model.LeaveRequestDay;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface LeaveRequestDayRepository extends JpaRepository<LeaveRequestDay, Long> {
    List<LeaveRequestDay> findByLeaveRequestIdOrderByLeaveDate(Long leaveRequestId);

    List<LeaveRequestDay> findByExemptedByExceptionIdIn(Collection<Long> exceptionIds);

    @Query("SELECT d FROM LeaveRequestDay d WHERE d.leaveRequest.id = :requestId AND d.leaveDate = :date")
    java.util.Optional<LeaveRequestDay> findByRequestAndDate(@Param("requestId") Long requestId, @Param("date") LocalDate date);

    @Query("SELECT COUNT(d) FROM LeaveRequestDay d WHERE d.leaveRequest.user.id = :userId " +
            "AND d.leaveYear = :year AND d.payType = 'PAID_ANNUAL' AND d.countsAgainstPeriod = true " +
            "AND d.leaveRequest.status IN ('PENDING', 'APPROVED') AND (:excludeId IS NULL OR d.leaveRequest.id <> :excludeId)")
    long countReservedAnnualDays(@Param("userId") Long userId, @Param("year") Integer year,
                                 @Param("excludeId") Long excludeId);

    @Query("SELECT d FROM LeaveRequestDay d WHERE d.leaveDate BETWEEN :startDate AND :endDate " +
            "AND d.countsAgainstPeriod = true AND d.leaveRequest.status IN ('PENDING', 'APPROVED')")
    List<LeaveRequestDay> findActiveDaysBetween(@Param("startDate") LocalDate startDate,
                                                @Param("endDate") LocalDate endDate);

    @Query("SELECT d.leaveDate FROM LeaveRequestDay d WHERE d.leaveRequest.user.id = :userId " +
            "AND d.leaveDate BETWEEN :startDate AND :endDate " +
            "AND d.countsAgainstPeriod = true AND d.leaveRequest.status = 'APPROVED'")
    List<LocalDate> findApprovedLeaveDatesForUserBetween(@Param("userId") Long userId,
                                                         @Param("startDate") LocalDate startDate,
                                                         @Param("endDate") LocalDate endDate);
}
