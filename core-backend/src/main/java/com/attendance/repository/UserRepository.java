package com.attendance.repository;

import com.attendance.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByResetToken(String resetToken);

    @Query("SELECT COUNT(u) FROM User u WHERE u.role = :role AND u.status != 'INACTIVE'")
    long countByRole(String role);

    @Query("SELECT COUNT(u) FROM User u WHERE u.status IS NULL OR UPPER(u.status) != 'INACTIVE'")
    long countActiveUsers();

    java.util.List<User> findByTenantId(Long tenantId);

    java.util.Optional<User> findByTenantIdAndId(Long tenantId, Long id);

    java.util.List<User> findByTenantIdAndIdIn(Long tenantId, java.util.Collection<Long> ids);

    boolean existsByEmployeeCode(String employeeCode);

    java.util.Optional<User> findByEmployeeCode(String employeeCode);

    // Lấy ra user cuối cùng có mã bắt đầu bằng một chuỗi cụ thể (Ví dụ: Tìm user
    // cuối cùng có mã bắt đầu bằng "KT26")
    java.util.Optional<com.attendance.model.User> findTopByEmployeeCodeStartingWithOrderByEmployeeCodeDesc(
            String prefix);

    long countByDepartmentEntityId(Long departmentId);

    java.util.List<User> findByDepartmentEntityId(Long departmentId);

    java.util.List<User> findByBranchId(Long branchId);

    java.util.List<User> findByTenantIdAndDepartmentEntityIdIn(Long tenantId, java.util.Collection<Long> departmentIds);

    java.util.List<User> findByTenantIdAndBranchIdIn(Long tenantId, java.util.Collection<Long> branchIds);

    @Query("SELECT u FROM User u WHERE u.tenantId = :tenantId AND u.id IN :ids " +
            "AND (:search IS NULL OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(u.employeeCode) LIKE LOWER(CONCAT('%', :search, '%'))) " +
            "AND (:departmentId IS NULL OR u.departmentEntity.id = :departmentId) " +
            "AND (:branchId IS NULL OR u.branch.id = :branchId) " +
            "AND (:status IS NULL OR u.status = :status)")
    Page<User> findUsersPaged(
            @Param("tenantId") Long tenantId,
            @Param("ids") Collection<Long> ids,
            @Param("search") String search,
            @Param("departmentId") Long departmentId,
            @Param("branchId") Long branchId,
            @Param("status") String status,
            Pageable pageable);
}
