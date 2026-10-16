package com.attendance.repository;

import com.attendance.model.TenantBankConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TenantBankConfigRepository extends JpaRepository<TenantBankConfig, Long> {

    Optional<TenantBankConfig> findByTenantIdAndIsDefaultTrue(Long tenantId);

    Optional<TenantBankConfig> findByTenantIdAndBankProvider(Long tenantId, String bankProvider);

    List<TenantBankConfig> findByTenantId(Long tenantId);
}
