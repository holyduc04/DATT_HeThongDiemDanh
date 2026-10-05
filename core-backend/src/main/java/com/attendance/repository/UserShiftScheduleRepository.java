package com.attendance.repository;

import com.attendance.model.UserShiftSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
