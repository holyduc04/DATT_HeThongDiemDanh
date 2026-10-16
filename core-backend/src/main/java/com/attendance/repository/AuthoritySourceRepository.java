package com.attendance.repository;

import com.attendance.model.AuthoritySource;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthoritySourceRepository extends JpaRepository<AuthoritySource, Long> {
    List<AuthoritySource> findBySubjectIdAndStatus(Long subjectId, String status);
    List<AuthoritySource> findByTenantIdAndSubjectIdAndStatus(Long tenantId, Long subjectId, String status);

    List<AuthoritySource> findBySubjectIdAndSourceType(Long subjectId, String sourceType);

    Optional<AuthoritySource> findFirstBySubjectIdAndSourceTypeAndRoleAssignmentRefAndStatus(
            Long subjectId, String sourceType, String roleAssignmentRef, com.attendance.enums.AuthoritySourceStatus status);
}
