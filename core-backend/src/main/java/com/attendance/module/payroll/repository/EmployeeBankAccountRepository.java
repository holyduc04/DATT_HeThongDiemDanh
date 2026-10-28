package com.attendance.module.payroll.repository;

import com.attendance.module.auth.model.User;

import com.attendance.module.payroll.model.EmployeeBankAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeBankAccountRepository extends JpaRepository<EmployeeBankAccount, Long> {
    Optional<EmployeeBankAccount> findByUserIdAndIsPrimaryTrue(Long userId);
    List<EmployeeBankAccount> findByUserId(Long userId);
}
