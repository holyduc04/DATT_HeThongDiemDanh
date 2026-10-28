package com.attendance.module.payroll.repository;

import com.attendance.module.auth.model.User;

import com.attendance.module.payroll.model.SalaryAdvance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import com.attendance.enums.ApprovalStatus;

@Repository
public interface SalaryAdvanceRepository extends JpaRepository<SalaryAdvance, Long> {

    List<SalaryAdvance> findByMonthAndYear(Integer month, Integer year);
    List<SalaryAdvance> findByMonthAndYearAndUserIdIn(Integer month, Integer year, java.util.Collection<Long> userIds);

    List<SalaryAdvance> findByMonthAndYearAndStatus(Integer month, Integer year, String status);

    List<SalaryAdvance> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<SalaryAdvance> findByUserIdAndMonthAndYear(Long userId, Integer month, Integer year);

    @Query("SELECT COALESCE(SUM(sa.amount), 0) FROM SalaryAdvance sa " +
           "WHERE sa.user.id = :userId AND sa.month = :month AND sa.year = :year " +
           "AND sa.status IN :statuses AND (:excludeId IS NULL OR sa.id <> :excludeId)")
    Long sumForLimit(@Param("userId") Long userId, @Param("month") Integer month,
                     @Param("year") Integer year, @Param("statuses") List<ApprovalStatus> statuses,
                     @Param("excludeId") Long excludeId);

    @Query("SELECT sa.user.id AS userId, SUM(sa.amount) AS totalAmount " +
           "FROM SalaryAdvance sa " +
           "WHERE sa.month = :month " +
           "  AND sa.year = :year " +
           "  AND sa.status = 'APPROVED' " +
           "GROUP BY sa.user.id")
    List<Object[]> sumApprovedAmountGroupByUser(
            @Param("month") Integer month,
            @Param("year") Integer year
    );

    @Query("SELECT sa.user.id AS userId, SUM(sa.amount) AS totalAmount " +
           "FROM SalaryAdvance sa WHERE sa.month = :month AND sa.year = :year " +
           "AND sa.status = 'APPROVED' AND sa.disbursementStatus = 'DISBURSED' " +
           "AND sa.bankVerifiedAt IS NOT NULL " +
           "GROUP BY sa.user.id")
    List<Object[]> sumDisbursedAmountGroupByUser(@Param("month") Integer month, @Param("year") Integer year);
}
