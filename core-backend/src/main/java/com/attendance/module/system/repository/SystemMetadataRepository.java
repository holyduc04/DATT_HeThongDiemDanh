package com.attendance.module.system.repository;

import com.attendance.module.system.model.SystemMetadata;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SystemMetadataRepository extends JpaRepository<SystemMetadata, Long> {

    Optional<SystemMetadata> findByConfigKey(String configKey);

    List<SystemMetadata> findByConfigGroup(String configGroup);

    List<SystemMetadata> findByConfigGroupOrderByConfigKeyAsc(String configGroup);

    boolean existsByConfigKey(String configKey);

    boolean existsByConfigKeyAndIdNot(String configKey, Long id);
}
