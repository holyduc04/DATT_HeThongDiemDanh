package com.attendance.repository;

import com.attendance.model.JobTitle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobTitleRepository extends JpaRepository<JobTitle, Long> {

    Optional<JobTitle> findByTitleCode(String titleCode);

    boolean existsByTitleCode(String titleCode);

    boolean existsByTitleCodeAndIdNot(String titleCode, Long id);

    List<JobTitle> findByStatusOrderByLevelDesc(String status);

    List<JobTitle> findAllByOrderByLevelDesc();
}
