package com.attendance.module.payroll.repository;

import com.attendance.module.auth.model.User;

import com.attendance.module.payroll.model.EmploymentProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmploymentProfileRepository extends JpaRepository<EmploymentProfile, Long> {
    Optional<EmploymentProfile> findByUserId(Long userId);
    List<EmploymentProfile> findByUserIdIn(Collection<Long> userIds);
}
