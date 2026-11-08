package com.attendance.module.leave.model;

import com.attendance.module.chatbot.engine.schema.EntitySchema;
import com.attendance.module.chatbot.engine.schema.SchemaField;
import com.attendance.module.chatbot.engine.subject.EntityType;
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
@EntitySchema(
        type = EntityType.ANNUAL_LEAVE_PERIOD,
        name = "Kỳ phép năm",
        aliases = {"kỳ phép", "quỹ phép năm", "định mức phép"}
)
public class AnnualLeavePeriod {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @SchemaField(label = "Năm phép", aliases = {"năm", "năm áp dụng"}, isPublic = true)
    @Column(name = "leave_year", nullable = false)
    private Integer leaveYear;

    @SchemaField(label = "Số ngày phép được cấp trong năm", aliases = {"ngày cấp", "phép được cấp", "tiêu chuẩn"}, isPublic = false)
    @Column(name = "granted_days", nullable = false)
    private Integer grantedDays = 0;

    @SchemaField(label = "Số ngày phép tồn năm trước", aliases = {"phép chuyển", "phép tồn năm ngoái"}, isPublic = false)
    @Column(name = "carryover_days", nullable = false)
    private Integer carryoverDays = 0;

    @SchemaField(label = "Số ngày phép điều chỉnh", aliases = {"ngày điều chỉnh", "thưởng phép"}, isPublic = false)
    @Column(name = "adjustment_days", nullable = false)
    private Integer adjustmentDays = 0;

    @SchemaField(label = "Số dư phép đầu kỳ", aliases = {"đầu kỳ", "số dư ban đầu"}, isPublic = false)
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
