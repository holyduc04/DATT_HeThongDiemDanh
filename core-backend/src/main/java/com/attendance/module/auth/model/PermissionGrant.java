package com.attendance.module.auth.model;

import com.attendance.enums.PermissionGrantSourceType;
import com.attendance.enums.PermissionGrantStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "permission_grants", uniqueConstraints = {
        @UniqueConstraint(
                name = "uq_perm_grant_user_perm_src_scope",
                columnNames = {"user_id", "permission_id", "source_type", "scope_key"}
        )
}, indexes = {
        @Index(name = "idx_perm_grant_eval", columnList = "user_id, status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PermissionGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "permission_id", nullable = false)
    private Permission permission;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 24, nullable = false)
    private PermissionGrantSourceType sourceType = PermissionGrantSourceType.ROLE;

    @Column(name = "source_ref", length = 64)
    private String sourceRef;

    @Column(name = "scope_type", length = 32, nullable = false)
    private String scopeType;

    @Column(name = "scope_key", length = 64, nullable = false)
    private String scopeKey;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private PermissionGrantStatus status = PermissionGrantStatus.ACTIVE;

    @Column(name = "valid_from", nullable = false)
    private LocalDateTime validFrom;

    @Column(name = "valid_to")
    private LocalDateTime validTo;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
