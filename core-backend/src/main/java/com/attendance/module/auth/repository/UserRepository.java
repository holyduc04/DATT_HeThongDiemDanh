package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT u FROM User u WHERE u.id = :id")
    java.util.Optional<User> findByIdForLeaveUpdate(@org.springframework.data.repository.query.Param("id") Long id);
    Optional<User> findByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    java.util.List<User> findByFullNameContainingIgnoreCase(String fullName);

    java.util.List<User> findByJobTitleEntity_TitleCodeIgnoreCase(String titleCode);

    Optional<User> findByResetToken(String resetToken);

    @Query("SELECT COUNT(u) FROM User u WHERE u.role = :role AND u.status != 'INACTIVE'")
    long countByRole(String role);

    @Query("SELECT COUNT(u) FROM User u WHERE u.status IS NULL OR UPPER(u.status) != 'INACTIVE'")
    long countActiveUsers();



    java.util.List<User> findByIdIn(java.util.Collection<Long> ids);

    boolean existsByEmployeeCode(String employeeCode);

    boolean existsByCitizenId(String citizenId);

    java.util.Optional<User> findByCitizenId(String citizenId);

    java.util.Optional<User> findByEmployeeCode(String employeeCode);

    // Lấy ra user cuối cùng có mã bắt đầu bằng một chuỗi cụ thể (Ví dụ: Tìm user
    // cuối cùng có mã bắt đầu bằng "KT26")
    java.util.Optional<com.attendance.module.auth.model.User> findTopByEmployeeCodeStartingWithOrderByEmployeeCodeDesc(
            String prefix);

    long countByDepartmentEntityId(Long departmentId);

    java.util.List<User> findByDepartmentEntityId(Long departmentId);
    java.util.List<User> findByJobTitleEntityId(Long jobTitleId);

    java.util.List<User> findByBranchId(Long branchId);

    java.util.List<User> findByDepartmentEntityIdIn(java.util.Collection<Long> departmentIds);

    java.util.List<User> findByBranchIdIn(java.util.Collection<Long> branchIds);

    @Query("SELECT DISTINCT u FROM User u JOIN u.systemRoles r WHERE r.id = :roleId")
    java.util.List<User> findBySystemRoleId(@Param("roleId") Long roleId);

    @Query("SELECT u FROM User u WHERE u.id IN :ids " +
            "AND (:search IS NULL OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(u.employeeCode) LIKE LOWER(CONCAT('%', :search, '%'))) " +
            "AND (:departmentId IS NULL OR u.departmentEntity.id = :departmentId) " +
            "AND (:branchId IS NULL OR u.branch.id = :branchId) " +
            "AND (:status IS NULL OR u.status = :status)")
    Page<User> findUsersPaged(
            @Param("ids") Collection<Long> ids,
            @Param("search") String search,
            @Param("departmentId") Long departmentId,
            @Param("branchId") Long branchId,
            @Param("status") String status,
            Pageable pageable);
}
