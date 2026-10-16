package com.attendance.repository;

import com.attendance.model.UserShiftSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserShiftScheduleRepository extends JpaRepository<UserShiftSchedule, Long> {
    
    Optional<UserShiftSchedule> findByUserIdAndScheduleDate(Long userId, Date scheduleDate);

    Optional<UserShiftSchedule> findByTenantIdAndUserIdAndScheduleDate(Long tenantId, Long userId, Date scheduleDate);
    
    List<UserShiftSchedule> findByScheduleDateBetween(Date startDate, Date endDate);

    List<UserShiftSchedule> findByTenantIdAndScheduleDateBetween(Long tenantId, Date startDate, Date endDate);

    List<UserShiftSchedule> findByTenantIdAndUserIdInAndScheduleDateBetween(Long tenantId,
            java.util.Collection<Long> userIds, Date startDate, Date endDate);

    List<UserShiftSchedule> findByUserIdAndScheduleDateBetween(Long userId, Date startDate, Date endDate);

    @Query("SELECT COUNT(s) FROM UserShiftSchedule s WHERE s.tenantId = :tenantId AND s.shift.id = :shiftId AND s.scheduleDate = :scheduleDate AND (:excludeUserId IS NULL OR s.user.id != :excludeUserId)")
    long countAssignedSlots(@Param("tenantId") Long tenantId, 
                           @Param("shiftId") Long shiftId, 
                           @Param("scheduleDate") Date scheduleDate, 
                           @Param("excludeUserId") Long excludeUserId);
}
