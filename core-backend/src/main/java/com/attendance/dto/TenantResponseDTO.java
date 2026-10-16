package com.attendance.dto;

import com.attendance.model.Tenant;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantResponseDTO {
    private Long id;
    private String tenantCode;
    private String tenantName;
    private String status;
    private String adminEmail;
    private String adminFullName;

    public static TenantResponseDTO fromEntity(Tenant tenant) {
        if (tenant == null) {
            return null;
        }
        return TenantResponseDTO.builder()
                .id(tenant.getId())
                .tenantCode(tenant.getTenantCode())
                .tenantName(tenant.getTenantName())
                .status(tenant.getStatus().value())
                .build();
    }

    public static TenantResponseDTO fromEntityWithAdmin(Tenant tenant, String adminEmail, String adminFullName) {
        if (tenant == null) {
            return null;
        }
        return TenantResponseDTO.builder()
                .id(tenant.getId())
                .tenantCode(tenant.getTenantCode())
                .tenantName(tenant.getTenantName())
                .status(tenant.getStatus().value())
                .adminEmail(adminEmail)
                .adminFullName(adminFullName)
                .build();
    }
}
