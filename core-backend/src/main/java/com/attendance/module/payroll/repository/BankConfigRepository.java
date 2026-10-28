package com.attendance.module.payroll.repository;

import com.attendance.module.payroll.model.BankConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BankConfigRepository extends JpaRepository<BankConfig, Long> {

    Optional<BankConfig> findByIsDefaultTrue();

    Optional<BankConfig> findByBankProvider(String bankProvider);

}
