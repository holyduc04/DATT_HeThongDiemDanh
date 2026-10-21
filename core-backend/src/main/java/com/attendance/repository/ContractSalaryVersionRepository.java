package com.attendance.repository;

import com.attendance.model.ContractSalaryVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ContractSalaryVersionRepository extends JpaRepository<ContractSalaryVersion, Long> {
    Optional<ContractSalaryVersion> findByUserIdAndStatus(Long userId, String status);
    List<ContractSalaryVersion> findByUserIdOrderByVersionNumberDesc(Long userId);
}
