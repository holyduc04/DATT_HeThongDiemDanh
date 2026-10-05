package com.attendance.repository;

import com.attendance.model.AttendanceCorrection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Repository
public interface AttendanceCorrectionRepository extends JpaRepository<AttendanceCorrection, Long> {
    List<AttendanceCorrection> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<AttendanceCorrection> findByTenantIdAndUserIdInOrderByCreatedAtDesc(Long tenantId, java.util.Collection<Long> userIds);

    List<AttendanceCorrection> findByStatusOrderByCreatedAtDesc(String status);

    List<AttendanceCorrection> findByTenantIdAndStatusAndUserIdInOrderByCreatedAtDesc(Long tenantId, String status, java.util.Collection<Long> userIds);

    @Modifying
    @Transactional
    @Query("DELETE FROM AttendanceCorrection c WHERE c.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);
}
