package com.attendance.module.attendance.repository;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.User;

import com.attendance.module.attendance.model.Attendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Attendance a WHERE a.id = :id")
    Optional<Attendance> findByIdForUpdate(@Param("id") Long id);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Attendance a WHERE a.user.id = :userId AND a.date = :date AND a.shift.id = :shiftId")
    Optional<Attendance> findByUserIdAndDateAndShiftIdForUpdate(@Param("userId") Long userId,
                                                                 @Param("date") Date date,
                                                                 @Param("shiftId") Long shiftId);

    List<Attendance> findByUserIdAndDateOrderByCheckInTimeDesc(Long userId, Date date);

    Optional<Attendance> findByUserIdAndDateAndShiftId(Long userId, Date date, Long shiftId);



    // Tìm bản ghi điểm danh gần nhất của nhân viên (Dùng cho check-out ca đêm)
    Optional<Attendance> findTopByUserIdOrderByCheckInTimeDesc(Long userId);

    @Query("SELECT a FROM Attendance a WHERE a.user.id = :userId AND a.checkOutTime IS NULL AND a.status IN (com.attendance.enums.AttendanceStatus.ON_TIME, com.attendance.enums.AttendanceStatus.LATE, com.attendance.enums.AttendanceStatus.OUT_TIME, com.attendance.enums.AttendanceStatus.REMOTE) ORDER BY a.checkInTime DESC LIMIT 1")
    Optional<Attendance> findActiveCheckInForCheckOut(@Param("userId") Long userId);

    @Query("SELECT a FROM Attendance a WHERE a.user.id = :userId AND a.checkOutTime IS NULL AND a.status IN (com.attendance.enums.AttendanceStatus.ON_TIME, com.attendance.enums.AttendanceStatus.LATE, com.attendance.enums.AttendanceStatus.OUT_TIME, com.attendance.enums.AttendanceStatus.REMOTE) ORDER BY a.checkInTime DESC")
    List<Attendance> findAllActiveCheckInsForCheckOut(@Param("userId") Long userId);

    @Query("SELECT a FROM Attendance a WHERE a.user.id = :userId AND a.checkOutTime IS NULL AND a.status = com.attendance.enums.AttendanceStatus.PENDING_REMOTE ORDER BY a.checkInTime DESC LIMIT 1")
    Optional<Attendance> findPendingRemoteCheckInForCheckOut(@Param("userId") Long userId);

    // 1. Lấy toàn bộ lịch sử điểm danh của công ty theo ngày (Dành cho Admin)
    List<Attendance> findByDate(java.sql.Date date);

    // 3. Dành cho EMPLOYEE: Chỉ lấy đúng lịch sử điểm danh của cá nhân nhân viên đó
    List<Attendance> findByDateAndUserId(java.sql.Date date, Long userId);

    List<Attendance> findByDateAndUserIdIn(java.sql.Date date, java.util.Collection<Long> userIds);

    List<Attendance> findByDateBetweenAndUserIdIn(java.sql.Date startDate, java.sql.Date endDate, java.util.Collection<Long> userIds);


    List<Attendance> findByDateBetweenOrderByDateAsc(java.sql.Date startDate, java.sql.Date endDate);

    List<Attendance> findByDateAndUser_Department(java.sql.Date date, String department);

    @Query("SELECT COUNT(a) FROM Attendance a WHERE a.user.id = :userId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status IN (com.attendance.enums.AttendanceStatus.ON_TIME, com.attendance.enums.AttendanceStatus.LATE, com.attendance.enums.AttendanceStatus.REMOTE)")
    long countWorkingDays(@Param("userId") Long userId, 
                          @Param("startDate") java.sql.Date startDate, 
                          @Param("endDate") java.sql.Date endDate);

    List<com.attendance.module.attendance.model.Attendance> findByUser(com.attendance.module.auth.model.User user);

    List<com.attendance.module.attendance.model.Attendance> findByUserIdIn(java.util.Collection<Long> userIds);

    // Lấy toàn công ty trong khoảng thời gian (Dành cho Admin)
    List<com.attendance.module.attendance.model.Attendance> findByDateBetween(java.sql.Date startDate, java.sql.Date endDate);

    // Lấy theo Phòng ban trong khoảng thời gian (Dành cho Manager hoặc Admin khi có lọc)
    List<com.attendance.module.attendance.model.Attendance> findByDateBetweenAndUser_Department(java.sql.Date startDate,
            java.sql.Date endDate, String department);

    List<Attendance> findByStatusOrderByDateDesc(com.attendance.enums.AttendanceStatus status);

    List<Attendance> findByStatusInOrderByDateDesc(java.util.Collection<AttendanceStatus> statuses);

    List<Attendance> findByUserIdAndStatusOrderByDateDesc(Long userId, AttendanceStatus status);


    @Modifying
    @Transactional
    @Query("DELETE FROM Attendance a WHERE a.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);
}
