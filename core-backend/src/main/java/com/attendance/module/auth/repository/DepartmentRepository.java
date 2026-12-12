package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.Department;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DepartmentRepository extends JpaRepository<Department, Long> {

    Optional<Department> findByDepartmentCode(String departmentCode);

    boolean existsByDepartmentCode(String departmentCode);

    boolean existsByDepartmentCodeAndIdNot(String departmentCode, Long id);

    List<Department> findByBranchId(Long branchId);

    List<Department> findByBranchIdAndStatus(Long branchId, com.attendance.enums.AccountStatus status);

    List<Department> findByStatus(com.attendance.enums.AccountStatus status);

    List<Department> findByParentId(Long parentId);







    List<Department> findByManagerId(Long managerId);

    @Query("select d from Department d left join fetch d.branch left join fetch d.manager where d.id in :ids")
    List<Department> findByIdInWithBranch(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Department d where d.id = :id")
    Optional<Department> lockById(@Param("id") Long id);

    @Query(value = "WITH RECURSIVE tree AS (" +
            "SELECT id FROM departments WHERE id IN (:roots) " +
            "UNION ALL SELECT d.id FROM departments d JOIN tree t ON d.parent_id = t.id " +
            ") SELECT id FROM tree", nativeQuery = true)
    List<Long> findSubtreeIds(@Param("roots") Collection<Long> roots);
}
