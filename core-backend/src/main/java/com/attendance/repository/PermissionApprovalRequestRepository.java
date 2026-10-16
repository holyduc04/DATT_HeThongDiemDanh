package com.attendance.repository;

import com.attendance.model.PermissionApprovalRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PermissionApprovalRequestRepository extends JpaRepository<PermissionApprovalRequest, Long> {
    List<PermissionApprovalRequest> findByTenantIdAndStatus(Long tenantId, String status);
    Page<PermissionApprovalRequest> findByTenantId(Long tenantId, Pageable pageable);
}
