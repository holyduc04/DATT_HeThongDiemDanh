package com.attendance.module.system.dto;

import com.attendance.module.system.model.PolicyVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

public class PolicyDTO {

    @Data
    @io.swagger.v3.oas.annotations.media.Schema(name = "PolicyRequest")
    public static class Request {
        @NotBlank
        @Size(max = 200)
        private String title;

        @NotBlank
        @Size(max = 80)
        private String category;

        @Size(max = 500)
        private String summary;

        @NotBlank
        private String content;

        @NotNull
        private PolicyVisibility visibility;

        private String requiredPermission;
        private Long departmentId;
        private LocalDate effectiveFrom;
        private LocalDate effectiveTo;
        private Boolean active = true;
    }

    @Data
    @io.swagger.v3.oas.annotations.media.Schema(name = "PolicyResponse")
    public static class Response {
        private Long id;
        private String title;
        private String category;
        private String summary;
        private String content;
        private PolicyVisibility visibility;
        private String requiredPermission;
        private Long departmentId;
        private String departmentName;
        private LocalDate effectiveFrom;
        private LocalDate effectiveTo;
        private Boolean active;
    }

    @Data
    public static class PermissionOption {
        private String code;
        private String name;
        private String module;
    }

    @Data
    public static class DepartmentOption {
        private Long id;
        private String name;
    }
}
