package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.UserRoleLevel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRoleLevelRepository extends JpaRepository<UserRoleLevel, Long> {
    Optional<UserRoleLevel> findByUserIdAndRoleId(Long userId, Long roleId);
}
