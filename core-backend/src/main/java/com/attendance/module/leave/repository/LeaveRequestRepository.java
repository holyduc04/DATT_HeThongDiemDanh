package com.attendance.module.leave.repository;

import com.attendance.module.leave.model.LeaveRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {

    @Query("SELECT l FROM LeaveRequest l WHERE l.startDate <= :endDate AND l.endDate >= :startDate")
    List<LeaveRequest> findOverlappingPeriod(@Param("startDate") java.sql.Date startDate,
                                            @Param("endDate") java.sql.Date endDate);

    // Tìm toàn bộ đơn của 1 nhân viên cụ thể (Sắp xếp mới nhất lên đầu)
    List<LeaveRequest> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<LeaveRequest> findByUserIdInOrderByCreatedAtDesc(java.util.Collection<Long> userIds);

    // Tìm toàn bộ đơn của cả công ty cho Admin xem (Sắp xếp mới nhất lên đầu)
    List<LeaveRequest> findAllByOrderByCreatedAtDesc();

    // Kiểm tra trùng lịch nghỉ phép / OT
    @Query("SELECT COUNT(l) FROM LeaveRequest l WHERE l.user.id = :userId " +
           "AND l.status IN ('PENDING', 'APPROVED') " +
           "AND (l.startDate <= :endDate AND l.endDate >= :startDate)")
    long countOverlappingRequests(@Param("userId") Long userId, 
                                  @Param("startDate") java.sql.Date startDate, 
                                  @Param("endDate") java.sql.Date endDate);

    // Tính tổng số ngày phép đã được duyệt trong khoảng thời gian
    @Query("SELECT COALESCE(SUM(TIMESTAMPDIFF(DAY, l.startDate, l.endDate) + 1), 0) FROM LeaveRequest l " +
           "WHERE l.user.id = :userId AND l.status = 'APPROVED' AND l.requestKind = 'LEAVE' AND l.payPolicy = 'NGHI_PHEP' " +
           "AND l.startDate >= :startDate AND l.startDate <= :endDate")
    Long sumApprovedLeaveDays(@Param("userId") Long userId, 
                              @Param("startDate") java.sql.Date startDate, 
                              @Param("endDate") java.sql.Date endDate);

    // Kiểm tra xem có đơn OT nào được duyệt trong ngày không
    @Query("SELECT COUNT(l) FROM LeaveRequest l WHERE l.user.id = :userId " +
           "AND l.status = 'APPROVED' AND l.requestKind = 'OVERTIME' " +
           "AND (l.startDate <= :date AND l.endDate >= :date)")
    long countApprovedOT(@Param("userId") Long userId, @Param("date") java.sql.Date date);

    @Query("SELECT l FROM LeaveRequest l WHERE l.user.id = :userId AND l.startDate = :date " +
           "AND l.otShiftId = :shiftId AND l.status = 'APPROVED' AND l.requestKind = 'OVERTIME'")
    List<LeaveRequest> findApprovedOvertimeForShift(@Param("userId") Long userId,
            @Param("date") java.sql.Date date, @Param("shiftId") Long shiftId);

    @Query("SELECT COUNT(l) FROM LeaveRequest l WHERE l.user.id = :userId " +
           "AND l.status IN ('PENDING', 'APPROVED') AND l.requestKind = 'OVERTIME' " +
           "AND l.otStartAt < :endAt AND l.otEndAt > :startAt")
    long countOverlappingOvertime(@Param("userId") Long userId,
            @Param("startAt") java.time.LocalDateTime startAt,
            @Param("endAt") java.time.LocalDateTime endAt);

    @Query("SELECT COUNT(l) FROM LeaveRequest l WHERE l.user.id = :userId " +
           "AND l.status IN ('PENDING', 'APPROVED') AND l.requestKind = 'LEAVE' " +
           "AND l.startDate <= :date AND l.endDate >= :date")
    long countTimeOffOnDate(@Param("userId") Long userId, @Param("date") java.sql.Date date);

    @Query("SELECT COUNT(l) FROM LeaveRequest l WHERE l.user.id = :userId " +
           "AND l.status IN ('PENDING', 'APPROVED') AND l.requestKind = 'LEAVE' " +
           "AND l.startDate <= :endDate AND l.endDate >= :startDate")
    long countOverlappingTimeOff(@Param("userId") Long userId,
            @Param("startDate") java.sql.Date startDate, @Param("endDate") java.sql.Date endDate);

    // ===========================================
    // LỆNH XÓA ĐƠN TỪ
    // ===========================================
    @Modifying
    @Transactional
    @Query("DELETE FROM LeaveRequest l WHERE l.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);
}
