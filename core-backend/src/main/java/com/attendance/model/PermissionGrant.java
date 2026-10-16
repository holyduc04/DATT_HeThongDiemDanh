package com.attendance.model;

import com.attendance.enums.PermissionGrantStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "permission_grants", uniqueConstraints = {
        @UniqueConstraint(name = "uq_perm_grant_src_perm_scope", columnNames = {"source_id", "permission_id", "scope_id"})
}, indexes = {
        @Index(name = "idx_perm_grant_eval", columnList = "tenant_id, subject_id, status")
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

    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_id", nullable = false)
    private AuthoritySource source;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "permission_id", nullable = false)
    private Permission permission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scope_id", nullable = false)
    private AuthorizationScope scope;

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
