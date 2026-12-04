package com.attendance.module.auth.dto;

import com.attendance.module.auth.model.SystemRole;
import lombok.*;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoleDTO {
    private Long id;
    private String roleCode;
    private String roleName;
    private String description;
    private Boolean isSystemDefault;
    private Set<String> permissionCodes;
    private Map<String, String> permissionScopeTypes;

    public static RoleDTO fromEntity(SystemRole role) {
        return fromEntity(role, Collections.emptyMap());
    }

    public static RoleDTO fromEntity(SystemRole role, Map<String, String> permissionScopeTypes) {
        if (role == null) {
            return null;
        }
        Map<String, String> safeScopes = permissionScopeTypes == null ? Collections.emptyMap() : permissionScopeTypes;
        Set<String> perms = new LinkedHashSet<>(safeScopes.keySet());

        return RoleDTO.builder()
                .id(role.getId())
                .roleCode(role.getRoleCode())
                .roleName(role.getRoleName())
                .description(role.getDescription())
                .isSystemDefault(Boolean.TRUE.equals(role.getIsSystemDefault()))
                .permissionCodes(perms)
                .permissionScopeTypes(safeScopes)
                .build();
    }
}
