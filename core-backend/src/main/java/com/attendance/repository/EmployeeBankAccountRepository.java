package com.attendance.repository;

import com.attendance.model.EmployeeBankAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeBankAccountRepository extends JpaRepository<EmployeeBankAccount, Long> {
    Optional<EmployeeBankAccount> findByTenantIdAndUserIdAndIsPrimaryTrue(Long tenantId, Long userId);
    List<EmployeeBankAccount> findByTenantIdAndUserId(Long tenantId, Long userId);
}
