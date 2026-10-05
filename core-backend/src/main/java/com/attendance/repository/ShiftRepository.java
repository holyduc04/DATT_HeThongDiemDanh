package com.attendance.repository;

import com.attendance.model.Shift;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ShiftRepository extends JpaRepository<Shift, Long> {
    List<Shift> findByTenantId(Long tenantId);

    Optional<Shift> findByTenantIdAndId(Long tenantId, Long id);
}
