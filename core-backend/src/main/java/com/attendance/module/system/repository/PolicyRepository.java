package com.attendance.module.system.repository;

import com.attendance.module.system.model.Policy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PolicyRepository extends JpaRepository<Policy, Long> {
    List<Policy> findAllByIsActiveTrueOrderByUpdatedAtDesc();
}
