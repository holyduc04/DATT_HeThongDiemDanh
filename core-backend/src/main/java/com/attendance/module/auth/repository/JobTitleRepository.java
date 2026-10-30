package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.JobTitle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobTitleRepository extends JpaRepository<JobTitle, Long> {

    Optional<JobTitle> findByTitleCode(String titleCode);

    boolean existsByTitleCode(String titleCode);

    boolean existsByTitleCodeAndIdNot(String titleCode, Long id);

    List<JobTitle> findByStatusOrderByLevelDesc(com.attendance.enums.AccountStatus status);

    List<JobTitle> findAllByOrderByLevelDesc();

    @Query("SELECT jt FROM JobTitle jt LEFT JOIN FETCH jt.permissions WHERE jt.id = :id")
    Optional<JobTitle> findByIdWithPermissions(@Param("id") Long id);

    @Query("SELECT DISTINCT jt FROM JobTitle jt LEFT JOIN FETCH jt.permissions ORDER BY jt.level DESC")
    List<JobTitle> findAllWithPermissions();
}
