package com.attendance.module.leave.model;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.MonthDay;

@Entity
@Table(name = "calendar_exceptions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class CalendarException {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "day_type", nullable = false, length = 32)
    private CalendarExceptionDayType dayType = CalendarExceptionDayType.PUBLIC_HOLIDAY;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Builder.Default
    @Column(name = "total_days", nullable = false)
    private Integer totalDays = 1;

    @Builder.Default
    @Column(name = "pay_multiplier", nullable = false, precision = 5, scale = 2)
    private BigDecimal payMultiplier = new BigDecimal("3.00");

    @Builder.Default
    @Column(name = "is_recurring_yearly", nullable = false)
    private Boolean isRecurringYearly = false;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "source_policy_id")
    private Long sourcePolicyId;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private AccountStatus status = AccountStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    public boolean isPublicHoliday() {
        return dayType == CalendarExceptionDayType.PUBLIC_HOLIDAY;
    }

    public boolean isCompensatoryWorkday() {
        return dayType == CalendarExceptionDayType.COMPENSATORY_WORKDAY;
    }

    public boolean isCompensatoryOff() {
        return dayType == CalendarExceptionDayType.COMPENSATORY_OFF;
    }

    public boolean isOverride() {
        return dayType == CalendarExceptionDayType.COMPENSATORY_WORKDAY
                || dayType == CalendarExceptionDayType.COMPENSATORY_OFF;
    }

    /** Kiểm tra bản ghi đang ACTIVE có phủ ngày {@code date} hay không (hỗ trợ cả lặp hằng năm theo MonthDay). */
    public boolean matchesDate(LocalDate date) {
        if (date == null || status != AccountStatus.ACTIVE || startDate == null || endDate == null) {
            return false;
        }
        if (Boolean.TRUE.equals(isRecurringYearly)) {
            MonthDay val = MonthDay.from(date);
            MonthDay start = MonthDay.from(startDate);
            MonthDay end = MonthDay.from(endDate);
            return start.compareTo(end) <= 0
                    ? val.compareTo(start) >= 0 && val.compareTo(end) <= 0
                    : val.compareTo(start) >= 0 || val.compareTo(end) <= 0;
        }
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }
}
