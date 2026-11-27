package com.attendance.module.leave.model;

import com.attendance.enums.AccountStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;

@Entity
@Table(name = "public_holidays")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class PublicHoliday {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "holiday_name", nullable = false)
    private String holidayName;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Builder.Default
    @Column(name = "total_days", nullable = false)
    private Integer totalDays = 1;

    @Builder.Default
    @Column(name = "pay_multiplier", nullable = false, precision = 4, scale = 2)
    private BigDecimal payMultiplier = new BigDecimal("3.00");

    @Builder.Default
    @Column(name = "is_recurring_yearly", nullable = false)
    private Boolean isRecurringYearly = false;

    @Column(name = "description", length = 500)
    private String description;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private AccountStatus status = AccountStatus.ACTIVE;

    /**
     * Khóa ngoại tùy chọn (nullable) trỏ về văn bản Thông báo nghỉ lễ trong bảng {@code policies}.
     * {@code NULL} nếu là ngày lễ cố định do quản trị viên nhập tay; khác {@code NULL} nếu được đồng bộ tự động từ Thông báo.
     */
    @Column(name = "source_policy_id")
    private Long sourcePolicyId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
