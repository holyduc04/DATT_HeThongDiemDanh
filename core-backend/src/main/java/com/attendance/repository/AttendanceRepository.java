package com.attendance.repository;

import com.attendance.model.Attendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    // Tìm kiếm lịch sử điểm danh của 1 nhân viên trong 1 ngày cụ thể
    Optional<Attendance> findByUserIdAndDate(Long userId, Date date);

    Optional<Attendance> findByTenantIdAndUserIdAndDate(Long tenantId, Long userId, Date date);

    Optional<Attendance> findByTenantIdAndId(Long tenantId, Long id);

    // Tìm bản ghi điểm danh gần nhất của nhân viên (Dùng cho check-out ca đêm)
    Optional<Attendance> findTopByUserIdOrderByCheckInTimeDesc(Long userId);

    @Query("SELECT a FROM Attendance a WHERE a.user.id = :userId AND a.checkOutTime IS NULL AND a.status IN (com.attendance.model.AttendanceStatus.ON_TIME, com.attendance.model.AttendanceStatus.LATE, com.attendance.model.AttendanceStatus.OUT_TIME) ORDER BY a.checkInTime DESC LIMIT 1")
    Optional<Attendance> findActiveCheckInForCheckOut(@Param("userId") Long userId);

    // 1. Lấy toàn bộ lịch sử điểm danh của công ty theo ngày (Dành cho Admin)
    List<Attendance> findByDate(java.sql.Date date);

    // 3. Dành cho EMPLOYEE: Chỉ lấy đúng lịch sử điểm danh của cá nhân nhân viên đó
    List<Attendance> findByDateAndUserId(java.sql.Date date, Long userId);

    List<Attendance> findByTenantIdAndDateAndUserIdIn(Long tenantId, java.sql.Date date, java.util.Collection<Long> userIds);

    List<Attendance> findByTenantIdAndDateBetweenAndUserIdIn(Long tenantId, java.sql.Date startDate,
            java.sql.Date endDate, java.util.Collection<Long> userIds);

    List<Attendance> findByTenantIdAndDateBetween(Long tenantId, java.sql.Date startDate, java.sql.Date endDate);

    List<Attendance> findByDateBetweenOrderByDateAsc(java.sql.Date startDate, java.sql.Date endDate);

    List<Attendance> findByDateAndUser_Department(java.sql.Date date, String department);

    @Query("SELECT COUNT(a) FROM Attendance a WHERE a.user.id = :userId " +
           "AND a.date >= :startDate AND a.date <= :endDate " +
           "AND a.status IN (com.attendance.model.AttendanceStatus.ON_TIME, com.attendance.model.AttendanceStatus.LATE, com.attendance.model.AttendanceStatus.REMOTE)")
    long countWorkingDays(@Param("userId") Long userId, 
                          @Param("startDate") java.sql.Date startDate, 
                          @Param("endDate") java.sql.Date endDate);

    List<com.attendance.model.Attendance> findByUser(com.attendance.model.User user);

    List<com.attendance.model.Attendance> findByTenantIdAndUserIdIn(Long tenantId, java.util.Collection<Long> userIds);

    // Lấy toàn công ty trong khoảng thời gian (Dành cho Admin)
    List<com.attendance.model.Attendance> findByDateBetween(java.sql.Date startDate, java.sql.Date endDate);

    // Lấy theo Phòng ban trong khoảng thời gian (Dành cho Manager hoặc Admin khi có lọc)
    List<com.attendance.model.Attendance> findByDateBetweenAndUser_Department(java.sql.Date startDate,
            java.sql.Date endDate, String department);

    List<Attendance> findByStatusOrderByDateDesc(com.attendance.model.AttendanceStatus status);

    List<Attendance> findByTenantIdAndStatusOrderByDateDesc(Long tenantId,
            com.attendance.model.AttendanceStatus status);

    @Modifying
    @Transactional
    @Query("DELETE FROM Attendance a WHERE a.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);

    @Modifying
    @Transactional
    @Query("UPDATE Attendance a SET a.snapshotPath = :path WHERE a.id = :id")
    void updateSnapshotPath(@Param("id") Long id, @Param("path") String path);

    @Modifying
    @Transactional
    @Query("UPDATE Attendance a SET a.snapshotOutPath = :path WHERE a.id = :id")
    void updateSnapshotOutPath(@Param("id") Long id, @Param("path") String path);
}
