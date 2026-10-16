package com.attendance.repository;

import com.attendance.model.RolePermissionScopeType;
import com.attendance.model.RolePermissionScopeType.Key;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RolePermissionScopeTypeRepository extends JpaRepository<RolePermissionScopeType, Key> {
    List<RolePermissionScopeType> findByRoleId(Long roleId);

    void deleteByRoleId(Long roleId);
}
