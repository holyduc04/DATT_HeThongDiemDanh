package com.attendance.module.leave.dto;

import com.attendance.enums.AccountStatus;

import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;

public class PublicHolidayDTO {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Long id;
        private String holidayName;
        private LocalDate startDate;
        private LocalDate endDate;
        private Integer totalDays;
        private BigDecimal payMultiplier;
        private Boolean isRecurringYearly;
        private String description;
        private String status;
        private Timestamp createdAt;
        private Timestamp updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Request {
        @NotBlank(message = "Tên ngày lễ không được để trống")
        @Size(max = 255, message = "Tên ngày lễ tối đa 255 ký tự")
        private String holidayName;

        @NotNull(message = "Ngày bắt đầu không được để trống")
        private LocalDate startDate;

        @NotNull(message = "Ngày kết thúc không được để trống")
        private LocalDate endDate;

        @Min(value = 1, message = "Tổng số ngày nghỉ tối thiểu là 1")
        @Builder.Default
        private Integer totalDays = 1;

        @DecimalMin(value = "1.00", message = "Hệ số lương tối thiểu là 1.00")
        @Builder.Default
        private BigDecimal payMultiplier = new BigDecimal("3.00");

        @Builder.Default
        private Boolean isRecurringYearly = false;

        @Size(max = 500, message = "Mô tả tối đa 500 ký tự")
        private String description;

        @Builder.Default
        private String status = com.attendance.enums.AccountStatus.ACTIVE.value();
    }
}
