package com.attendance.module.auth.dto;

import com.attendance.enums.AccountStatus;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;
import com.attendance.enums.UserRole;

import java.sql.Timestamp;

public class JobTitleDTO {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Long id;
        private String titleCode;
        private String titleName;
        private Integer level;
        private String defaultRole;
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
        @NotBlank(message = "Mã chức danh không được để trống")
        @Size(max = 50, message = "Mã chức danh tối đa 50 ký tự")
        private String titleCode;

        @NotBlank(message = "Tên chức danh không được để trống")
        @Size(max = 255, message = "Tên chức danh tối đa 255 ký tự")
        private String titleName;

        @Min(value = 1, message = "Cấp bậc tối thiểu là 1")
        @Max(value = 10, message = "Cấp bậc tối đa là 10")
        @Builder.Default
        private Integer level = 1;

        @Builder.Default
        private String defaultRole = UserRole.EMPLOYEE.value();

        @Size(max = 500, message = "Mô tả tối đa 500 ký tự")
        private String description;

        @Builder.Default
        private String status = com.attendance.enums.AccountStatus.ACTIVE.value();
    }
}
