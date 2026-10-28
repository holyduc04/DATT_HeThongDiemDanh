package com.attendance.module.auth.dto;

import com.attendance.module.auth.model.Permission;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PermissionDTO {
    private Long id;
    private String code;
    private String name;
    private String module;
    private String description;

    public static PermissionDTO fromEntity(Permission permission) {
        if (permission == null) {
            return null;
        }
        return PermissionDTO.builder()
                .id(permission.getId())
                .code(permission.getCode())
                .name(permission.getName())
                .module(permission.getModule())
                .description(permission.getDescription())
                .build();
    }
}
