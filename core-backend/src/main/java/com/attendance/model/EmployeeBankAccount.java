package com.attendance.model;

import com.attendance.enums.EmployeeBankAccountStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "employee_bank_accounts", indexes = {
        @Index(name = "idx_emp_bank_user", columnList = "tenant_id, user_id, is_primary")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmployeeBankAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "account_number_encrypted")
    private String accountNumberEncrypted;

    @Column(name = "account_last4", length = 8, nullable = false)
    private String accountLast4;

    @Column(name = "account_name", length = 150, nullable = false)
    private String accountName;

    @Column(name = "bank_name", length = 120, nullable = false)
    private String bankName;

    @Column(name = "bank_bin", length = 16)
    private String bankBin;

    @Column(name = "is_primary", nullable = false)
    @Builder.Default
    private Boolean isPrimary = true;

    @Column(name = "status", length = 24, nullable = false)
    @Builder.Default
    @Enumerated(EnumType.STRING)
    private EmployeeBankAccountStatus status = EmployeeBankAccountStatus.VERIFIED;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
