package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.PermissionGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface PermissionGrantRepository extends JpaRepository<PermissionGrant, Long> {

    @Query("SELECT g FROM PermissionGrant g " +
           "JOIN FETCH g.permission p " +
           "JOIN FETCH g.scope s " +
           "WHERE g.subjectId = :subjectId " +
           "AND g.status = 'ACTIVE' " +
           "AND (g.validTo IS NULL OR g.validTo > :now)")
    List<PermissionGrant> findActiveGrantsForSubject(@Param("subjectId") Long subjectId, @Param("now") LocalDateTime now);

    @Query("SELECT g FROM PermissionGrant g " +
           "JOIN FETCH g.permission p " +
           "JOIN FETCH g.scope s " +
           "WHERE g.subjectId = :subjectId " +
           "AND p.code = :permissionCode " +
           "AND g.status = 'ACTIVE' " +
           "AND (g.validTo IS NULL OR g.validTo > :now)")
    List<PermissionGrant> findActiveGrantsForSubjectAndPermission(
            @Param("subjectId") Long subjectId,
            @Param("permissionCode") String permissionCode,
            @Param("now") LocalDateTime now);

    List<PermissionGrant> findBySourceIdIn(List<Long> sourceIds);
}
