package com.attendance.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "tenant_bank_configs", uniqueConstraints = {
        @UniqueConstraint(name = "uk_tenant_bank_provider", columnNames = {"tenant_id", "bank_provider"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantBankConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Builder.Default
    @Column(name = "bank_provider", nullable = false, length = 30)
    private String bankProvider = "VIETINBANK"; // VIETINBANK, VIETCOMBANK, SEPAY

    @Column(name = "corporate_account_no", length = 30)
    private String corporateAccountNo;

    @Column(name = "corporate_account_name", length = 150)
    private String corporateAccountName;

    @Column(name = "client_id", length = 150)
    private String clientId;

    @Column(name = "client_secret", length = 500)
    private String clientSecret; // Mã hóa AES-256

    @Column(name = "public_key", columnDefinition = "TEXT")
    private String publicKey; // Định dạng RSA X.509 PEM

    @Column(name = "private_key", columnDefinition = "TEXT")
    private String privateKey; // Mã hóa AES-256

    @Column(name = "bank_public_key", columnDefinition = "TEXT")
    private String bankPublicKey; // Khóa công khai của Ngân hàng

    @Column(name = "api_endpoint", length = 255)
    private String apiEndpoint;

    @Column(name = "webhook_secret", length = 255)
    private String webhookSecret; // Mã hóa AES-256

    @Builder.Default
    @Column(name = "is_default", nullable = false)
    private Boolean isDefault = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
