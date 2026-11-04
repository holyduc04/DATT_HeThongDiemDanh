package com.attendance.module.schedule.repository;

import com.attendance.enums.ApprovalStatus;
import com.attendance.module.schedule.model.ShiftChangeRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

@Repository
public interface ShiftChangeRequestRepository extends JpaRepository<ShiftChangeRequest, Long> {

    List<ShiftChangeRequest> findByUserIdOrderByCreatedAtDesc(Long userId);

    @Query("SELECT r FROM ShiftChangeRequest r WHERE r.user.id = :userId OR r.targetUser.id = :userId ORDER BY r.createdAt DESC")
    List<ShiftChangeRequest> findVisibleToPeer(@Param("userId") Long userId);


    List<ShiftChangeRequest> findByStatusOrderByCreatedAtDesc(ApprovalStatus status);



    List<ShiftChangeRequest> findAllByOrderByCreatedAtDesc();

    void deleteByUserId(Long userId);
}
