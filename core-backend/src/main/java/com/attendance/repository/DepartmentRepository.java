package com.attendance.repository;

import com.attendance.model.Department;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

@Repository
public interface DepartmentRepository extends JpaRepository<Department, Long> {

    Optional<Department> findByDepartmentCode(String departmentCode);

    boolean existsByDepartmentCode(String departmentCode);

    boolean existsByDepartmentCodeAndIdNot(String departmentCode, Long id);

    List<Department> findByBranchId(Long branchId);

    List<Department> findByBranchIdAndStatus(Long branchId, String status);

    List<Department> findByStatus(String status);

    List<Department> findByParentId(Long parentId);

    List<Department> findByTenantIdAndManagerId(Long tenantId, Long managerId);

    @Query(value = "WITH RECURSIVE tree AS (" +
            "SELECT id FROM departments WHERE tenant_id = :tenantId AND id IN (:roots) " +
            "UNION ALL SELECT d.id FROM departments d JOIN tree t ON d.parent_id = t.id " +
            "WHERE d.tenant_id = :tenantId) SELECT id FROM tree", nativeQuery = true)
    List<Long> findSubtreeIds(@Param("tenantId") Long tenantId, @Param("roots") java.util.Collection<Long> roots);
}
