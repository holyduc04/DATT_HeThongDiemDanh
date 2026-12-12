package com.attendance.module.leave.repository;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.leave.model.EmployeeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeRequestRepository extends JpaRepository<EmployeeRequest, Long> {

    Optional<EmployeeRequest> findByIdAndRequestType(Long id, EmployeeRequestType requestType);

    Optional<EmployeeRequest> findByIdAndRequestTypeIn(Long id, Collection<EmployeeRequestType> requestTypes);

    List<EmployeeRequest> findByRequestTypeOrderByCreatedAtDesc(EmployeeRequestType requestType);

    List<EmployeeRequest> findByRequestTypeAndUserIdOrderByCreatedAtDesc(EmployeeRequestType requestType, Long userId);

    List<EmployeeRequest> findByRequestTypeInAndUserIdOrderByCreatedAtDesc(
            Collection<EmployeeRequestType> requestTypes, Long userId);

    List<EmployeeRequest> findByRequestTypeInAndUserIdInOrderByCreatedAtDesc(
            Collection<EmployeeRequestType> requestTypes, Collection<Long> userIds);

    List<EmployeeRequest> findByRequestTypeAndStatusOrderByCreatedAtDesc(EmployeeRequestType requestType, ApprovalStatus status);

    List<EmployeeRequest> findByRequestTypeAndStatusAndUserIdInOrderByCreatedAtDesc(
            EmployeeRequestType requestType, ApprovalStatus status, Collection<Long> userIds);

    List<EmployeeRequest> findByRequestTypeAndStatusAndStartDateBetween(
            EmployeeRequestType requestType, ApprovalStatus status, Date startDate, Date endDate);

    List<EmployeeRequest> findByRequestTypeAndUserIdAndStartDateAndStatus(
            EmployeeRequestType requestType, Long userId, Date startDate, ApprovalStatus status);

    List<EmployeeRequest> findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            EmployeeRequestType requestType, Long userId, Collection<ApprovalStatus> statuses, Date endDate, Date startDate);

    @Query("SELECT r FROM EmployeeRequest r WHERE r.requestType IN :types AND r.startDate <= :endDate AND r.endDate >= :startDate")
    List<EmployeeRequest> findOverlappingPeriod(
            @Param("types") Collection<EmployeeRequestType> types,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate);

    @Query("SELECT COUNT(r) FROM EmployeeRequest r WHERE r.user.id = :userId " +
           "AND r.requestType IN :types " +
           "AND r.status IN ('PENDING', 'APPROVED') " +
           "AND r.startDate <= :endDate AND r.endDate >= :startDate")
    long countOverlappingRequests(
            @Param("userId") Long userId,
            @Param("types") Collection<EmployeeRequestType> types,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate);

    boolean existsByRequestTypeAndAttendanceIdAndStatus(
            EmployeeRequestType requestType, Long attendanceId, ApprovalStatus status);

    boolean existsByAttendanceId(Long attendanceId);

    void deleteByUserId(Long userId);
}
