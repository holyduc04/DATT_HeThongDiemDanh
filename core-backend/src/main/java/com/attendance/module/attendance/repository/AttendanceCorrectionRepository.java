package com.attendance.module.attendance.repository;

import com.attendance.enums.ApprovalStatus;

import com.attendance.module.attendance.model.AttendanceCorrection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Repository
public interface AttendanceCorrectionRepository extends JpaRepository<AttendanceCorrection, Long> {
    boolean existsByAttendanceIdAndStatus(Long attendanceId, ApprovalStatus status);

    List<AttendanceCorrection> findByStatusAndTargetDateBetween(
            com.attendance.enums.ApprovalStatus status, java.sql.Date first, java.sql.Date last);
    List<AttendanceCorrection> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<AttendanceCorrection> findByUserIdInOrderByCreatedAtDesc(java.util.Collection<Long> userIds);

    List<AttendanceCorrection> findByStatusOrderByCreatedAtDesc(ApprovalStatus status);

    List<AttendanceCorrection> findByStatusAndUserIdInOrderByCreatedAtDesc(ApprovalStatus status, java.util.Collection<Long> userIds);

    @Modifying
    @Transactional
    @Query("DELETE FROM AttendanceCorrection c WHERE c.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);
}
