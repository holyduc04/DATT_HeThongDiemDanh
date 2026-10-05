package com.attendance.repository;

import com.attendance.model.ShiftChangeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ShiftChangeRequestRepository extends JpaRepository<ShiftChangeRequest, Long> {

    List<ShiftChangeRequest> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<ShiftChangeRequest> findByTenantIdAndUserIdOrderByCreatedAtDesc(Long tenantId, Long userId);

    List<ShiftChangeRequest> findByStatusOrderByCreatedAtDesc(String status);

    List<ShiftChangeRequest> findByTenantIdAndStatusOrderByCreatedAtDesc(Long tenantId, String status);

    java.util.Optional<ShiftChangeRequest> findByTenantIdAndId(Long tenantId, Long id);

    List<ShiftChangeRequest> findAllByOrderByCreatedAtDesc();

    void deleteByUserId(Long userId);
}
