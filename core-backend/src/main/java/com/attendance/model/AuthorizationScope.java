package com.attendance.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "authorization_scopes", uniqueConstraints = {
        @UniqueConstraint(name = "uq_auth_scope_tenant_type_key", columnNames = {"tenant_id", "scope_type", "target_key"})
}, indexes = {
        @Index(name = "idx_auth_scope_lookup", columnList = "tenant_id, scope_type, department_id, branch_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthorizationScope {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "scope_type", length = 32, nullable = false)
    private String scopeType; // SCOPE_SELF, SCOPE_DEPT_DIRECT, SCOPE_UNIT_TREE, SCOPE_ASSIGNED_BRANCH, SCOPE_TENANT, SCOPE_PLATFORM

    @Column(name = "target_kind", length = 32, nullable = false)
    @Builder.Default
    private String targetKind = "NONE"; // NONE, DEPARTMENT, BRANCH

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "target_key", length = 64, nullable = false)
    private String targetKey; // SELF, TENANT, PLATFORM, DEPARTMENT:1, BRANCH:2

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
