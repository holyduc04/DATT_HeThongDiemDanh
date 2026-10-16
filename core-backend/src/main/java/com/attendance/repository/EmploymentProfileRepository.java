package com.attendance.repository;

import com.attendance.model.EmploymentProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmploymentProfileRepository extends JpaRepository<EmploymentProfile, Long> {
    Optional<EmploymentProfile> findByTenantIdAndUserId(Long tenantId, Long userId);
    Optional<EmploymentProfile> findByUserId(Long userId);
}
