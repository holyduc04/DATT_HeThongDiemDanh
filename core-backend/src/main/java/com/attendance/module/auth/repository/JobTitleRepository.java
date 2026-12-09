package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.JobTitle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobTitleRepository extends JpaRepository<JobTitle, Long> {

    Optional<JobTitle> findByTitleCode(String titleCode);

    Optional<JobTitle> findFirstByTitleNameIgnoreCase(String titleName);

    boolean existsByTitleCode(String titleCode);

    boolean existsByTitleCodeAndIdNot(String titleCode, Long id);

    List<JobTitle> findByStatusOrderByLevelDesc(com.attendance.enums.AccountStatus status);

    List<JobTitle> findAllByOrderByLevelDesc();
}
