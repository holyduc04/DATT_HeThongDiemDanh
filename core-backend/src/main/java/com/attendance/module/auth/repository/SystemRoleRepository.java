package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.SystemRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SystemRoleRepository extends JpaRepository<SystemRole, Long> {
    Optional<SystemRole> findByRoleCode(String roleCode);
    boolean existsByRoleCode(String roleCode);
    List<SystemRole> findByIdIn(Collection<Long> ids);
}
