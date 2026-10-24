package com.attendance.repository;

import com.attendance.model.SalaryAdvance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SalaryAdvanceRepository extends JpaRepository<SalaryAdvance, Long> {

    List<SalaryAdvance> findByMonthAndYear(Integer month, Integer year);
    List<SalaryAdvance> findByMonthAndYearAndUserIdIn(Integer month, Integer year, java.util.Collection<Long> userIds);

    List<SalaryAdvance> findByMonthAndYearAndStatus(Integer month, Integer year, String status);

    List<SalaryAdvance> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<SalaryAdvance> findByUserIdAndMonthAndYear(Long userId, Integer month, Integer year);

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
}
