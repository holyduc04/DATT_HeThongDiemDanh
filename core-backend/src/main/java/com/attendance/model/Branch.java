package com.attendance.model;

import com.attendance.enums.AccountStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

@Entity
@Table(name = "branches")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "branch_code", unique = true, nullable = false, length = 50)
    private String branchCode;

    @Column(name = "branch_name", nullable = false)
    private String branchName;

    @Column(name = "address", nullable = false, length = 500)
    private String address;

    @Column(name = "latitude", nullable = false)
    private Double latitude;

    @Column(name = "longitude", nullable = false)
    private Double longitude;

    @Builder.Default
    @Column(name = "radius_meters", nullable = false)
    private Double radiusMeters = 100.0;

    @Builder.Default
    @Column(name = "accuracy_tolerance_meters", nullable = false)
    private Double accuracyToleranceMeters = 50.0;

    @Builder.Default
    @Column(name = "max_allowed_accuracy", nullable = false)
    private Double maxAllowedAccuracy = 150.0;

    @Column(name = "allowed_ip_ranges", length = 500)
    private String allowedIpRanges;

    @Column(name = "wifi_ssid", length = 100)
    private String wifiSsid;

    @Builder.Default
    @Column(name = "verification_mode", nullable = false, length = 50)
    private String verificationMode = "GPS_OR_IP";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private User manager;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Branch parent;

    @Builder.Default
    @Column(name = "is_headquarters", nullable = false)
    private Boolean isHeadquarters = false;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private AccountStatus status = AccountStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
