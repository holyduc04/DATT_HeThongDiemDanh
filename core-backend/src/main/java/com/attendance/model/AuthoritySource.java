package com.attendance.model;

import com.attendance.enums.AuthoritySourceStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "authority_sources", indexes = {
        @Index(name = "idx_auth_src_subject", columnList = "tenant_id, subject_id, status"),
        @Index(name = "idx_auth_src_parent", columnList = "parent_source_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthoritySource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "subject_id", nullable = false)
    private Long subjectId;

    @Column(name = "source_type", length = 32, nullable = false)
    private String sourceType; // ROLE_APPOINTMENT, DELEGATION, DIRECT_GRANT, PLATFORM_BOOTSTRAP

    @Column(name = "role_assignment_ref", length = 64)
    private String roleAssignmentRef;

    @Column(name = "parent_source_id")
    private Long parentSourceId;

    @Column(name = "approval_id")
    private Long approvalId;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private AuthoritySourceStatus status = AuthoritySourceStatus.ACTIVE;

    @Column(name = "valid_from", nullable = false)
    private LocalDateTime validFrom;

    @Column(name = "valid_to")
    private LocalDateTime validTo;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
