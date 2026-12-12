package com.attendance.module.leave.repository;

import com.attendance.module.leave.model.AnnualLeavePeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AnnualLeavePeriodRepository extends JpaRepository<AnnualLeavePeriod, Long> {
    Optional<AnnualLeavePeriod> findByUserIdAndLeaveYear(Long userId, Integer leaveYear);
    List<AnnualLeavePeriod> findByLeaveYear(Integer leaveYear);
}
