package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.DomainPermission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DomainPermissionRepository extends JpaRepository<DomainPermission, Long> {
    List<DomainPermission> findByDomain(String domain);
}
