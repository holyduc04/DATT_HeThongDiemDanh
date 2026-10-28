package com.attendance.module.leave.dto;

import com.attendance.enums.AccountStatus;

import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.sql.Timestamp;

public class LeaveTypeDTO {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Long id;
        private String typeCode;
        private String typeName;
        private Boolean isPaid;
        private BigDecimal salaryRate;
        private Boolean deductAnnualLeave;
        private Boolean requiresAttachment;
        private Integer maxDaysAllowed;
        private Integer approvalTiers;
        private String status;
        private Timestamp createdAt;
        private Timestamp updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Request {
        @NotBlank(message = "Mã loại nghỉ phép không được để trống")
        @Size(max = 50, message = "Mã loại nghỉ phép tối đa 50 ký tự")
        private String typeCode;

        @NotBlank(message = "Tên loại nghỉ phép không được để trống")
        @Size(max = 255, message = "Tên loại nghỉ phép tối đa 255 ký tự")
        private String typeName;

        @Builder.Default
        private Boolean isPaid = true;

        @DecimalMin(value = "0.00", message = "Tỷ lệ hưởng lương tối thiểu là 0.00%")
        @DecimalMax(value = "100.00", message = "Tỷ lệ hưởng lương tối đa là 100.00%")
        @Builder.Default
        private BigDecimal salaryRate = new BigDecimal("100.00");

        @Builder.Default
        private Boolean deductAnnualLeave = false;

        @Builder.Default
        private Boolean requiresAttachment = false;

        @Min(value = 1, message = "Số ngày tối đa phải lớn hơn 0")
        private Integer maxDaysAllowed;

        @Min(value = 1, message = "Số cấp phê duyệt tối thiểu là 1")
        @Max(value = 2, message = "Số cấp phê duyệt tối đa là 2")
        @Builder.Default
        private Integer approvalTiers = 1;

        @Builder.Default
        private String status = com.attendance.enums.AccountStatus.ACTIVE.value();
    }
}
