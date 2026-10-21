package com.attendance.repository;

import com.attendance.model.PayrollRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRevisionRepository extends JpaRepository<PayrollRevision, Long> {

    Optional<PayrollRevision> findByRunIdAndRevisionNumber(Long runId, Integer revisionNumber);


    List<PayrollRevision> findByRunIdOrderByRevisionNumberDesc(Long runId);
}
