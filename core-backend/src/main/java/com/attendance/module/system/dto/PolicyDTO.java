package com.attendance.module.system.dto;

import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.model.PolicyVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public class PolicyDTO {

    @Data
    public static class HolidayItem {
        private String holidayName;
        private LocalDate startDate;
        private LocalDate endDate;
        private BigDecimal payMultiplier = new BigDecimal("3.00");
        private String sourceSnippet;
    }

    @Data
    public static class WorkingDayOverrideItem {
        private LocalDate workDate;
        private LocalDate endDate;
        private Boolean isWorkingDay = true;
        private String reason;
        private String sourceSnippet;
        private Long branchId;
        private Long departmentId;
        private Long shiftId;
        private LocalTime overrideStartTime;
        private LocalTime overrideEndTime;
        private Boolean countsInNominalWorkdays;
        private BigDecimal excusePayRate;
        private Boolean exemptAnnualLeave;
        private String otDayType;
        private Boolean waiveLate;
        private Boolean waiveEarlyLeave;
        private Boolean allowRemoteWithoutGps;
        private String scopeWarning;
    }

    @Data
    public static class RoleCompensationPolicyItem {
        private Long roleId;
        private String roleCode;
        private String roleName;
        private Integer roleLevel = 0;
        private String domain = "ALL";
        private BigDecimal minBaseSalary;
        private BigDecimal referenceBaseSalary;
        private BigDecimal maxBaseSalary;
        private BigDecimal monthlyAllowance;
        private LocalDate effectiveFrom;
        private String decisionReference;
        private String notes;
    }

    @Data
    public static class OvertimeRatePolicyItem {
        private String dayType;
        private String timeBand;
        private BigDecimal multiplier;
    }

    @Data
    @io.swagger.v3.oas.annotations.media.Schema(name = "PolicyRequest")
    public static class Request {
        @NotBlank
        @Size(max = 200)
        private String title;

        @NotBlank
        @Size(max = 80)
        private String category;

        private PolicyDocumentType documentType = PolicyDocumentType.POLICY;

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
        private Long replacesPolicyId;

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
        private Double standardWorkHoursPerDay;
        private Double otRateNormal;

        private Boolean syncHolidays = false;
        private List<HolidayItem> holidays;

        private Boolean syncWorkingDayOverrides = false;
        private List<WorkingDayOverrideItem> workingDayOverrides;

        private Boolean syncRoleCompensationPolicies = false;
        private List<RoleCompensationPolicyItem> roleCompensationPolicies;

        private Boolean syncOvertimeRatePolicies = false;
        private List<OvertimeRatePolicyItem> overtimeRatePolicies;
    }

    @Data
    @io.swagger.v3.oas.annotations.media.Schema(name = "PolicyResponse")
    public static class Response {
        private Long id;
        private String title;
        private String category;
        private PolicyDocumentType documentType;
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
        private Double standardWorkHoursPerDay;
        private Double otRateNormal;
        private List<HolidayItem> holidays;
        private List<WorkingDayOverrideItem> workingDayOverrides;
        private List<RoleCompensationPolicyItem> roleCompensationPolicies;
        private List<OvertimeRatePolicyItem> overtimeRatePolicies;
        private ScheduleSyncSummary syncSummary;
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
        private List<HolidayItem> suggestedHolidays;
        private List<WorkingDayOverrideItem> suggestedWorkingDayOverrides;
        private List<RoleCompensationPolicyItem> suggestedRoleCompensationPolicies;
        private List<OvertimeRatePolicyItem> suggestedOvertimeRatePolicies;
        private Boolean aiExtracted;
        private List<String> warnings;
    }

    @Data
    public static class ExtractParametersRequest {
        @NotBlank
        private String text;
        private String title;
        private LocalDate effectiveFrom;
    }

    @Data
    public static class ScheduleSyncPreviewRequest {
        private Long policyId;
        private PolicyVisibility visibility = PolicyVisibility.PUBLIC;
        private Long departmentId;
        private Boolean syncHolidays = false;
        private List<HolidayItem> holidays;
        private Boolean syncWorkingDayOverrides = false;
        private List<WorkingDayOverrideItem> workingDayOverrides;
    }

    @Data
    public static class ScheduleSyncSummary {
        private boolean eligibleForCompanySync = true;
        private int holidayRangesSynced;
        private int holidayDaysCount;
        private int compensatoryOffCount;
        private int compensatoryWorkdayCount;
        private int autoShiftsRemoved;
        private int autoShiftsCreated;
        private int manualShiftConflicts;
        private int leaveDaysExempted;
        private List<LocalDate> lockedPeriodDates = List.of();
        private List<String> warnings = List.of();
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
        private List<HolidayItem> suggestedHolidays;
        private List<WorkingDayOverrideItem> suggestedWorkingDayOverrides;
        private List<RoleCompensationPolicyItem> suggestedRoleCompensationPolicies;
        private List<OvertimeRatePolicyItem> suggestedOvertimeRatePolicies;
        private Boolean aiExtracted;
        private List<String> warnings;
    }

    @Data
    public static class LiveParametersResponse {
        private Integer gracePeriodMinutes;
        private Double standardWorkHoursPerDay;
        private Long advanceMaxPerRequest;
        private Long advanceMaxPerMonth;
        private String advancePolicySourceNote;
        private BigDecimal otWeekdayRate;
        private BigDecimal otWeekendRate;
        private BigDecimal otHolidayRate;
        private Integer month;
        private Integer year;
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
