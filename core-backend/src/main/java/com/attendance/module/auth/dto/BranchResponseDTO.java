package com.attendance.module.auth.dto;

import com.attendance.module.auth.model.Branch;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Timestamp;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchResponseDTO {
    private Long id;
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
    private String managerName;
    private String managerEmail;
    private Long parentId;
    private String parentName;
    private String parentCode;
    private List<BranchResponseDTO> children;
    private Boolean isHeadquarters;
    private String status;
    private Timestamp createdAt;
    private Timestamp updatedAt;

    public static BranchResponseDTO fromEntity(Branch branch) {
        if (branch == null) {
            return null;
        }

        Long parentId = null;
        String parentName = null;
        String parentCode = null;
        if (branch.getParent() != null) {
            parentId = branch.getParent().getId();
            parentName = branch.getParent().getBranchName();
            parentCode = branch.getParent().getBranchCode();
        }

        return BranchResponseDTO.builder()
                .id(branch.getId())
                .branchCode(branch.getBranchCode())
                .branchName(branch.getBranchName())
                .address(branch.getAddress())
                .latitude(branch.getLatitude())
                .longitude(branch.getLongitude())
                .radiusMeters(branch.getRadiusMeters())
                .accuracyToleranceMeters(branch.getAccuracyToleranceMeters())
                .maxAllowedAccuracy(branch.getMaxAllowedAccuracy())
                .allowedIpRanges(branch.getAllowedIpRanges())
                .wifiSsid(branch.getWifiSsid())
                .verificationMode(branch.getVerificationMode())
                .managerId(branch.getManager() != null ? branch.getManager().getId() : null)
                .managerName(branch.getManager() != null ? branch.getManager().getFullName() : null)
                .managerEmail(branch.getManager() != null ? branch.getManager().getEmail() : null)
                .parentId(parentId)
                .parentName(parentName)
                .parentCode(parentCode)
                .isHeadquarters(branch.getIsHeadquarters())
                .status(branch.getStatus().value())
                .createdAt(branch.getCreatedAt())
                .updatedAt(branch.getUpdatedAt())
                .build();
    }
}
