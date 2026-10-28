package com.attendance.module.leave.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;

@Entity
@Table(name = "annual_leave_periods")
@Getter
@Setter
public class AnnualLeavePeriod {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "leave_year", nullable = false)
    private Integer leaveYear;
    @Column(name = "granted_days", nullable = false)
    private Integer grantedDays = 0;
    @Column(name = "carryover_days", nullable = false)
    private Integer carryoverDays = 0;
    @Column(name = "adjustment_days", nullable = false)
    private Integer adjustmentDays = 0;
    @Column(name = "opening_days", nullable = false)
    private Integer openingDays = 0;
    @Column(name = "legacy_unverified_opening_days")
    private Integer legacyUnverifiedOpeningDays;
    @Column(name = "legacy_opening_verified", nullable = false)
    private Boolean legacyOpeningVerified = false;
    @Column(name = "source_note")
    private String sourceNote;

    @Column(name = "qualifying_months")
    private Integer qualifyingMonths;
    @Column(name = "statutory_exact_days", precision = 8, scale = 4)
    private BigDecimal statutoryExactDays;
    @Column(name = "statutory_rounded_days")
    private Integer statutoryRoundedDays;
    @Column(name = "statutory_base_days")
    private Integer statutoryBaseDays;
    @Column(name = "statutory_seniority_days")
    private Integer statutorySeniorityDays;
    @Column(name = "entitlement_basis", length = 500)
    private String entitlementBasis;
    @Column(name = "entitlement_certified_by")
    private Long entitlementCertifiedBy;
    @Column(name = "entitlement_certified_at")
    private LocalDateTime entitlementCertifiedAt;
    @Column(name = "entitlement_category", length = 24)
    private String entitlementCategory;
    @Column(name = "entitlement_service_start_date")
    private LocalDate entitlementServiceStartDate;

    public int totalDays() {
        return openingDays + grantedDays + carryoverDays + adjustmentDays;
    }
}
