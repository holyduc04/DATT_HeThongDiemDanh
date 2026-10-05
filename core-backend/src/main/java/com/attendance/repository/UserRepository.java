package com.attendance.repository;

import com.attendance.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByResetToken(String resetToken);

    @Query("SELECT COUNT(u) FROM User u WHERE u.role = :role AND u.status != 'INACTIVE'")
    long countByRole(String role);

    java.util.List<User> findByTenantId(Long tenantId);

    java.util.List<User> findByTenantIdAndIdIn(Long tenantId, java.util.Collection<Long> ids);

    // Lấy ra user cuối cùng có mã bắt đầu bằng một chuỗi cụ thể (Ví dụ: Tìm user
    // cuối cùng có mã bắt đầu bằng "KT26")
    java.util.Optional<com.attendance.model.User> findTopByEmployeeCodeStartingWithOrderByEmployeeCodeDesc(
            String prefix);

    long countByDepartmentEntityId(Long departmentId);

    java.util.List<User> findByDepartmentEntityId(Long departmentId);

    java.util.List<User> findByBranchId(Long branchId);

    java.util.List<User> findByTenantIdAndDepartmentEntityIdIn(Long tenantId, java.util.Collection<Long> departmentIds);

    java.util.List<User> findByTenantIdAndBranchIdIn(Long tenantId, java.util.Collection<Long> branchIds);
}
