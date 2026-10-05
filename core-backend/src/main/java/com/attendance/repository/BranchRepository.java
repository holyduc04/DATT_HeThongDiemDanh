package com.attendance.repository;

import com.attendance.model.Branch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

@Repository
public interface BranchRepository extends JpaRepository<Branch, Long> {
    Optional<Branch> findByBranchCode(String branchCode);
    List<Branch> findByStatus(String status);
    Optional<Branch> findByIsHeadquartersTrue();
    boolean existsByBranchCode(String branchCode);

    List<Branch> findByTenantIdAndManagerId(Long tenantId, Long managerId);

    @Query(value = "WITH RECURSIVE tree AS (" +
            "SELECT id FROM branches WHERE tenant_id = :tenantId AND id IN (:roots) " +
            "UNION ALL SELECT b.id FROM branches b JOIN tree t ON b.parent_id = t.id " +
            "WHERE b.tenant_id = :tenantId) SELECT id FROM tree", nativeQuery = true)
    List<Long> findSubtreeIds(@Param("tenantId") Long tenantId, @Param("roots") java.util.Collection<Long> roots);
}
