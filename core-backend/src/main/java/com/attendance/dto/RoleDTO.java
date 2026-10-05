package com.attendance.dto;

import com.attendance.model.SystemRole;
import lombok.*;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoleDTO {
    private Long id;
    private Long tenantId;
    private String roleCode;
    private String roleName;
    private String description;
    private Boolean isSystemDefault;
    private Set<String> permissionCodes;

    public static RoleDTO fromEntity(SystemRole role) {
        if (role == null) {
            return null;
        }
        Set<String> perms = role.getPermissions() != null
                ? role.getPermissions().stream().map(p -> p.getCode()).collect(Collectors.toSet())
                : Collections.emptySet();

        return RoleDTO.builder()
                .id(role.getId())
                .tenantId(role.getTenantId())
                .roleCode(role.getRoleCode())
                .roleName(role.getRoleName())
                .description(role.getDescription())
                .isSystemDefault(Boolean.TRUE.equals(role.getIsSystemDefault()))
                .permissionCodes(perms)
                .build();
    }
}
