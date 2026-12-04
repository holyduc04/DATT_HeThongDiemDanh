package com.attendance.module.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchRequestDTO {
    private String branchCode;
    private String branchName;
    private String address;
    @jakarta.validation.constraints.DecimalMin("-90")
    @jakarta.validation.constraints.DecimalMax("90")
    private Double latitude;
    @jakarta.validation.constraints.DecimalMin("-180")
    @jakarta.validation.constraints.DecimalMax("180")
    private Double longitude;
    @jakarta.validation.constraints.Positive
    private Double radiusMeters;
    @jakarta.validation.constraints.PositiveOrZero
    private Double accuracyToleranceMeters;
    @jakarta.validation.constraints.Positive
    private Double maxAllowedAccuracy;
    private String allowedIpRanges;
    private String wifiSsid;
    private String verificationMode;
    private Long managerId;
    private Long parentId;
    private Boolean isHeadquarters;
    private String status;
}
