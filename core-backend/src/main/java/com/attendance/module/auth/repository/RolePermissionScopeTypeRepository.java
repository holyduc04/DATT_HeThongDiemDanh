package com.attendance.module.auth.repository;

import com.attendance.module.auth.model.RolePermissionScopeType;
import com.attendance.module.auth.model.RolePermissionScopeType.Key;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Collection;

@Repository
public interface RolePermissionScopeTypeRepository extends JpaRepository<RolePermissionScopeType, Key> {
    List<RolePermissionScopeType> findByRoleId(Long roleId);

    List<RolePermissionScopeType> findByRoleIdIn(Collection<Long> roleIds);

    void deleteByRoleId(Long roleId);
}
