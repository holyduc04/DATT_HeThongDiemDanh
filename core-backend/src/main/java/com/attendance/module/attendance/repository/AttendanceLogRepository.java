package com.attendance.module.attendance.repository;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.module.attendance.model.AttendanceLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface AttendanceLogRepository extends JpaRepository<AttendanceLog, Long> {

    List<AttendanceLog> findByAttendanceIdOrderByEventTimeAsc(Long attendanceId);

    boolean existsByAttendanceId(Long attendanceId);

    List<AttendanceLog> findByAttendanceIdInOrderByEventTimeAsc(Collection<Long> attendanceIds);

    Optional<AttendanceLog> findTopByAttendanceIdAndEventTypeOrderByEventTimeDescIdDesc(
            Long attendanceId,
            AttendanceLogEventType eventType);

    void deleteByAttendanceIdIn(Collection<Long> attendanceIds);

    @Modifying
    @Transactional
    @Query("UPDATE AttendanceLog l SET l.snapshotPath = :path WHERE l.id = :id")
    void updateSnapshotPath(@Param("id") Long id, @Param("path") String path);
}
