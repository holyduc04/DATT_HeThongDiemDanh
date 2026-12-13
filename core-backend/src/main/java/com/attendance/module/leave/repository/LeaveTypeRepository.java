package com.attendance.module.leave.repository;

import com.attendance.enums.AccountStatus;
import com.attendance.module.leave.model.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LeaveTypeRepository extends JpaRepository<LeaveType, Long> {

    Optional<LeaveType> findByTypeCode(String typeCode);

    boolean existsByTypeCode(String typeCode);

    boolean existsByTypeCodeAndIdNot(String typeCode, Long id);

    List<LeaveType> findByStatus(AccountStatus status);
}
