package com.attendance.repository;

import com.attendance.model.ApprovalDecision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ApprovalDecisionRepository extends JpaRepository<ApprovalDecision, Long> {
    List<ApprovalDecision> findByTenantIdAndRequestTypeAndRequestId(Long tenantId, String requestType, Long requestId);
    List<ApprovalDecision> findByTenantIdAndApproverId(Long tenantId, Long approverId);
}
