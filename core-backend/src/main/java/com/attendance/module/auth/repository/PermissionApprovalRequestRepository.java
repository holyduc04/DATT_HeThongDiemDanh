package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.PermissionApprovalRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PermissionApprovalRequestRepository extends JpaRepository<PermissionApprovalRequest, Long> {
    List<PermissionApprovalRequest> findByStatus(String status);
}
