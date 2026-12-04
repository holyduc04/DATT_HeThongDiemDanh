package com.attendance.module.leave.repository;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.leave.model.EmployeeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeRequestRepository extends JpaRepository<EmployeeRequest, Long> {

    Optional<EmployeeRequest> findByIdAndRequestType(Long id, EmployeeRequestType requestType);

    List<EmployeeRequest> findByRequestTypeOrderByCreatedAtDesc(EmployeeRequestType requestType);

    List<EmployeeRequest> findByRequestTypeAndUserIdOrderByCreatedAtDesc(EmployeeRequestType requestType, Long userId);

    List<EmployeeRequest> findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType requestType, ApprovalStatus status);

    List<EmployeeRequest> findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
            EmployeeRequestType requestType, ApprovalStatus status, Collection<Long> userIds);

    List<EmployeeRequest> findByRequestTypeAndStatusAndStartDateBetween(
            EmployeeRequestType requestType, ApprovalStatus status, Date startDate, Date endDate);

    boolean existsByRequestTypeAndAttendanceIdAndStatus(
            EmployeeRequestType requestType, Long attendanceId, ApprovalStatus status);

    void deleteByUserId(Long userId);
}
