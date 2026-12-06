package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.UserRoleLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRoleLevelRepository extends JpaRepository<UserRoleLevel, UserRoleLevel.UserRoleKey> {
    Optional<UserRoleLevel> findByUserIdAndRoleId(Long userId, Long roleId);

    @Modifying
    @Query(value = "UPDATE user_roles SET level = :level WHERE user_id = :userId AND role_id = :roleId", nativeQuery = true)
    int updateLevel(@Param("userId") Long userId, @Param("roleId") Long roleId, @Param("level") int level);
}
