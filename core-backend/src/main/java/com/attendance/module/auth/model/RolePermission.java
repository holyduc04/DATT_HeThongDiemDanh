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
 * Liên kết giữa {@code system_roles} và {@code permissions} kèm phạm vi dữ liệu mặc định ({@code scope_type}).
 */
@Entity
@Table(name = "role_permissions")
@IdClass(RolePermission.Key.class)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RolePermission {

    @Id
    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Id
    @Column(name = "permission_id", nullable = false)
    private Long permissionId;

    @Builder.Default
    @Column(name = "scope_type", nullable = false, length = 32)
    private String scopeType = "SCOPE_SELF";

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
