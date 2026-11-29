package com.attendance.module.leave.repository;

import com.attendance.module.leave.model.WorkingDayOverride;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface WorkingDayOverrideRepository extends JpaRepository<WorkingDayOverride, Long> {
    List<WorkingDayOverride> findAllByOrderByWorkDateAsc();
    List<WorkingDayOverride> findByWorkDate(LocalDate workDate);
    List<WorkingDayOverride> findBySourcePolicyIdOrderByWorkDateAsc(Long sourcePolicyId);
    void deleteBySourcePolicyId(Long sourcePolicyId);
}
