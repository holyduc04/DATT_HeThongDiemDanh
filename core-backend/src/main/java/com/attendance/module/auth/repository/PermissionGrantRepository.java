package com.attendance.module.auth.repository;

import com.attendance.enums.PermissionGrantSourceType;
import com.attendance.enums.PermissionGrantStatus;
import com.attendance.module.auth.model.PermissionGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface PermissionGrantRepository extends JpaRepository<PermissionGrant, Long> {

    @Query("SELECT g FROM PermissionGrant g "
            + "JOIN FETCH g.permission p "
            + "WHERE g.userId = :userId "
            + "AND g.status = com.attendance.enums.PermissionGrantStatus.ACTIVE "
            + "AND (g.validTo IS NULL OR g.validTo > :now)")
    List<PermissionGrant> findActiveGrantsForSubject(
            @Param("userId") Long userId,
            @Param("now") LocalDateTime now
    );

    @Query("SELECT g FROM PermissionGrant g "
            + "JOIN FETCH g.permission p "
            + "WHERE g.userId = :userId "
            + "AND UPPER(p.module) = UPPER(:module) "
            + "AND g.status = com.attendance.enums.PermissionGrantStatus.ACTIVE "
            + "AND (g.validTo IS NULL OR g.validTo > :now)")
    List<PermissionGrant> findActiveGrantsForSubjectAndModule(
            @Param("userId") Long userId,
            @Param("module") String module,
            @Param("now") LocalDateTime now
    );

    @Query("SELECT g FROM PermissionGrant g "
            + "JOIN FETCH g.permission p "
            + "WHERE g.userId = :userId "
            + "AND p.code = :permissionCode "
            + "AND g.status = com.attendance.enums.PermissionGrantStatus.ACTIVE "
            + "AND (g.validTo IS NULL OR g.validTo > :now)")
    List<PermissionGrant> findActiveGrantsForSubjectAndPermission(
            @Param("userId") Long userId,
            @Param("permissionCode") String permissionCode,
            @Param("now") LocalDateTime now
    );

    List<PermissionGrant> findByUserIdAndSourceTypeAndStatus(
            Long userId,
            PermissionGrantSourceType sourceType,
            PermissionGrantStatus status
    );

    List<PermissionGrant> findByUserIdAndSourceTypeAndSourceRefAndStatus(
            Long userId,
            PermissionGrantSourceType sourceType,
            String sourceRef,
            PermissionGrantStatus status
    );

    Optional<PermissionGrant> findByUserIdAndPermissionIdAndSourceTypeAndScopeKey(
            Long userId,
            Long permissionId,
            PermissionGrantSourceType sourceType,
            String scopeKey
    );
}
