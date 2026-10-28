package com.attendance.module.auth.dto;

import lombok.*;

import java.util.Set;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoleRequestDTO {
    private String roleCode;
    private String roleName;
    private String description;
    private Set<String> permissionCodes;
}
