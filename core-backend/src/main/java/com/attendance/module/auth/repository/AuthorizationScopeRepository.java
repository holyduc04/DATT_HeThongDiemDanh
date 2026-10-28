package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.AuthorizationScope;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthorizationScopeRepository extends JpaRepository<AuthorizationScope, Long> {
    Optional<AuthorizationScope> findByScopeTypeAndTargetKey(String scopeType, String targetKey);
    List<AuthorizationScope> findByScopeType(String scopeType);
}
