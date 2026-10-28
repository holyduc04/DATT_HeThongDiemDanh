package com.attendance.module.leave.repository;

import com.attendance.module.leave.model.ApprovalDecision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ApprovalDecisionRepository extends JpaRepository<ApprovalDecision, Long> {
    List<ApprovalDecision> findByRequestTypeAndRequestId(String requestType, Long requestId);
    List<ApprovalDecision> findByApproverId(Long approverId);
}
