package com.attendance.module.payroll.repository;

import com.attendance.module.auth.model.User;

import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.enums.ContractSalaryVersionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

import java.time.LocalDate;

import java.util.List;
import java.util.Optional;

@Repository
public interface ContractSalaryVersionRepository extends JpaRepository<ContractSalaryVersion, Long> {
    Optional<ContractSalaryVersion> findByUserIdAndStatus(Long userId, String status);
    List<ContractSalaryVersion> findByUserIdOrderByVersionNumberDesc(Long userId);

    @Query("select v from ContractSalaryVersion v where v.userId = :userId and v.status in ('ACTIVE', 'SUPERSEDED') and v.effectiveDate <= :asOf order by v.effectiveDate desc, v.versionNumber desc")
    List<ContractSalaryVersion> findEffectiveApproved(@Param("userId") Long userId, @Param("asOf") LocalDate asOf);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from ContractSalaryVersion v where v.id = :id")
    Optional<ContractSalaryVersion> findForApproval(@Param("id") Long id);
}
