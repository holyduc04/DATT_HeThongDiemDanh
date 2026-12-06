package com.attendance.module.attendance.verification;

import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.FaceVerificationJobStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface FaceVerificationJobRepository extends JpaRepository<FaceVerificationJob, Long> {

    Optional<FaceVerificationJob> findByJobUuid(String jobUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM FaceVerificationJob j WHERE j.jobUuid = :jobUuid")
    Optional<FaceVerificationJob> findByJobUuidForUpdate(@Param("jobUuid") String jobUuid);

    Optional<FaceVerificationJob> findByIdempotencyKey(String idempotencyKey);

    @Query("""
            SELECT COUNT(j) > 0 FROM FaceVerificationJob j
            WHERE j.userId = :userId
              AND j.workDate = :workDate
              AND j.shiftId = :shiftId
              AND j.eventType = :eventType
              AND j.status IN :statuses
            """)
    boolean existsActiveJob(
            @Param("userId") Long userId,
            @Param("workDate") Date workDate,
            @Param("shiftId") Long shiftId,
            @Param("eventType") AttendanceLogEventType eventType,
            @Param("statuses") Collection<FaceVerificationJobStatus> statuses);

    List<FaceVerificationJob> findTop50ByStatusOrderByCapturedAtAsc(FaceVerificationJobStatus status);

    @Query("""
            SELECT j FROM FaceVerificationJob j
            WHERE j.status IN :statuses
              AND j.publishedAt IS NOT NULL
              AND j.publishedAt < :cutoff
            ORDER BY j.publishedAt ASC
            """)
    List<FaceVerificationJob> findStuckJobs(
            @Param("statuses") Collection<FaceVerificationJobStatus> statuses,
            @Param("cutoff") LocalDateTime cutoff,
            Pageable pageable);

    @Query("""
            SELECT j FROM FaceVerificationJob j
            WHERE j.framesCleaned = false
              AND j.status IN :statuses
              AND j.updatedAt < :cutoff
            ORDER BY j.updatedAt ASC
            """)
    List<FaceVerificationJob> findCleanupCandidates(
            @Param("statuses") Collection<FaceVerificationJobStatus> statuses,
            @Param("cutoff") LocalDateTime cutoff,
            Pageable pageable);

    @Query("""
            SELECT j FROM FaceVerificationJob j
            WHERE j.userId IN :userIds
              AND (:statuses IS NULL OR j.status IN :statuses)
              AND (:workDate IS NULL OR j.workDate = :workDate)
            ORDER BY j.capturedAt DESC
            """)
    List<FaceVerificationJob> findForAdminReview(
            @Param("userIds") Collection<Long> userIds,
            @Param("statuses") Collection<FaceVerificationJobStatus> statuses,
            @Param("workDate") Date workDate,
            Pageable pageable);
}
