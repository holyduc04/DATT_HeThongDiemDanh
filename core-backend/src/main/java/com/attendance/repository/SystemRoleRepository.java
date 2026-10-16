package com.attendance.repository;

import com.attendance.model.SystemRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SystemRoleRepository extends JpaRepository<SystemRole, Long> {
    List<SystemRole> findByTenantId(Long tenantId);
    Optional<SystemRole> findByTenantIdAndRoleCode(Long tenantId, String roleCode);
    Optional<SystemRole> findByRoleCodeAndTenantIdIsNull(String roleCode);
    Optional<SystemRole> findByRoleCode(String roleCode);
    Optional<SystemRole> findByIdAndTenantId(Long id, Long tenantId);
    boolean existsByTenantIdAndRoleCode(Long tenantId, String roleCode);
    List<SystemRole> findByTenantIdAndIdIn(Long tenantId, Collection<Long> ids);

    @Query("SELECT r FROM SystemRole r LEFT JOIN FETCH r.permissions WHERE r.tenantId = :tenantId AND r.id = :id")
    Optional<SystemRole> findByIdWithPermissions(@Param("tenantId") Long tenantId, @Param("id") Long id);

    @Query("SELECT DISTINCT r FROM SystemRole r LEFT JOIN FETCH r.permissions WHERE r.tenantId = :tenantId")
    List<SystemRole> findByTenantIdWithPermissions(@Param("tenantId") Long tenantId);
}
