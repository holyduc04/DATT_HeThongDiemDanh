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
    private Double latitude;
    private Double longitude;
    private Double radiusMeters;
    private Double accuracyToleranceMeters;
    private Double maxAllowedAccuracy;
    private String allowedIpRanges;
    private String wifiSsid;
    private String verificationMode;
    private Long managerId;
    private Long parentId;
    private Boolean isHeadquarters;
    private String status;
}
