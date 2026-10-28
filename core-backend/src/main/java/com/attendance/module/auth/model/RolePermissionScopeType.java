package com.attendance.module.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * Data-owned default scope for a permission included by a role. Runtime reads
 * this mapping when a role appointment is provisioned; it never derives a
 * permission from a role enum.
 */
@Entity
@Table(name = "role_permission_scope_types")
@IdClass(RolePermissionScopeType.Key.class)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RolePermissionScopeType {

    @Id
    @Column(name = "role_id")
    private Long roleId;

    @Id
    @Column(name = "permission_id")
    private Long permissionId;

    @Column(name = "scope_type", nullable = false, length = 32)
    private String scopeType;

    @Getter
    @Setter
    @EqualsAndHashCode
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private Long roleId;
        private Long permissionId;
    }
}
