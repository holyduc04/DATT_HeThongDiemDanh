package com.attendance.module.system.repository;

import com.attendance.module.system.model.SystemConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SystemConfigRepository extends JpaRepository<SystemConfig, Long> {
    Optional<SystemConfig> findByConfigKey(String configKey);
    List<SystemConfig> findByConfigGroupOrderByConfigKeyAsc(String configGroup);
    List<SystemConfig> findAllByOrderByConfigGroupAscConfigKeyAsc();
}
