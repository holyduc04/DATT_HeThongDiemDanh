package com.attendance.module.system.dto;

import com.attendance.module.system.model.PolicyVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

public class PolicyDTO {

    @Data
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

        @Size(max = 500)
        private String attachmentUrl;

        @Size(max = 255)
        private String attachmentName;

        @Size(max = 50)
        private String fileType;
        private Boolean syncOperationalParameters = false;
        private Integer gracePeriodMinutes;
        private Long penaltyAmount;
        private Double standardWorkHours;
        private Double otRateNormal;
    }

    @Data
    public static class Response {
        private Long id;
        private String title;
        private String category;
        private String summary;
        private String content;
        private String attachmentUrl;
        private String attachmentName;
        private String fileType;
        private PolicyVisibility visibility;
        private String requiredPermission;
        private Long departmentId;
        private String departmentName;
        private LocalDate effectiveFrom;
        private LocalDate effectiveTo;
        private Boolean active;
        private Integer gracePeriodMinutes;
        private Long penaltyAmount;
        private Double standardWorkHours;
        private Double otRateNormal;
    }

    @Data
    public static class DocumentUploadResponse {
        private String fileUrl;
        private String fileName;
        private String fileType;
        private String extractedText;
        private String detectedCategory;
        private Integer suggestedGracePeriodMinutes;
        private Long suggestedPenaltyAmount;
        private Double suggestedStandardWorkHours;
        private Double suggestedOtRateNormal;
        private LocalDate suggestedEffectiveFrom;
        private Boolean isGracePeriodFromDocument;
        private Boolean isPenaltyAmountFromDocument;
        private Boolean isStandardWorkHoursFromDocument;
        private Boolean isOtRateNormalFromDocument;
    }

    @Data
    public static class ExtractParametersRequest {
        @NotBlank
        private String text;
    }

    @Data
    public static class ExtractParametersResponse {
        private String detectedCategory;
        private Integer suggestedGracePeriodMinutes;
        private Long suggestedPenaltyAmount;
        private Double suggestedStandardWorkHours;
        private Double suggestedOtRateNormal;
        private LocalDate suggestedEffectiveFrom;
        private Boolean isGracePeriodFromDocument;
        private Boolean isPenaltyAmountFromDocument;
        private Boolean isStandardWorkHoursFromDocument;
        private Boolean isOtRateNormalFromDocument;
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
