package com.attendance.module.schedule.repository;

import com.attendance.module.schedule.model.UserShiftSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserShiftScheduleRepository extends JpaRepository<UserShiftSchedule, Long> {
    
    List<UserShiftSchedule> findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(Long userId, Date scheduleDate);

    Optional<UserShiftSchedule> findByUserIdAndScheduleDateAndShiftId(Long userId, Date scheduleDate, Long shiftId);

    boolean existsByUserIdAndScheduleDateGreaterThanEqual(Long userId, Date fromDate);

    
    List<UserShiftSchedule> findByScheduleDateBetween(Date startDate, Date endDate);


    List<UserShiftSchedule> findByUserIdInAndScheduleDateBetween(java.util.Collection<Long> userIds, Date startDate, Date endDate);

    List<UserShiftSchedule> findByUserIdAndScheduleDateBetween(Long userId, Date startDate, Date endDate);

    @Query("SELECT COUNT(s) FROM UserShiftSchedule s WHERE s.shift.id = :shiftId AND s.scheduleDate = :scheduleDate AND (:excludeUserId IS NULL OR s.user.id != :excludeUserId)")
    long countAssignedSlots(
                           @Param("shiftId") Long shiftId, 
                           @Param("scheduleDate") Date scheduleDate, 
                           @Param("excludeUserId") Long excludeUserId);

    @Query("select count(distinct s.user.id) from UserShiftSchedule s where s.department.id = :departmentId " +
            "and s.shift.id = :shiftId and s.scheduleDate = :scheduleDate and s.user.id not in :excludedUserIds")
    long countDepartmentAssignedSlots(@Param("departmentId") Long departmentId,
                                      @Param("shiftId") Long shiftId,
                                      @Param("scheduleDate") Date scheduleDate,
                                      @Param("excludedUserIds") java.util.Collection<Long> excludedUserIds);

    @Query("select s.scheduleDate, count(distinct s.user.id) from UserShiftSchedule s " +
            "where s.department.id = :departmentId and s.shift.id = :shiftId " +
            "and s.scheduleDate >= :fromDate group by s.scheduleDate")
    List<Object[]> countFutureDepartmentAssignmentsByDate(@Param("departmentId") Long departmentId,
                                                           @Param("shiftId") Long shiftId,
                                                           @Param("fromDate") Date fromDate);
}
