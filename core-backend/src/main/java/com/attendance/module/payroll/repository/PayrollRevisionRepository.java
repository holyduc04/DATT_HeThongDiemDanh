package com.attendance.module.payroll.repository;

import com.attendance.module.payroll.model.PayrollRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRevisionRepository extends JpaRepository<PayrollRevision, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select revision from PayrollRevision revision where revision.id = :id")
    Optional<PayrollRevision> findByIdForUpdate(@Param("id") Long id);

    Optional<PayrollRevision> findByRunIdAndRevisionNumber(Long runId, Integer revisionNumber);


    List<PayrollRevision> findByRunIdOrderByRevisionNumberDesc(Long runId);
}
