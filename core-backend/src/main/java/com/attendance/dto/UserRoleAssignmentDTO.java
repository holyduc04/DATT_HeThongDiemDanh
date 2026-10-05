package com.attendance.dto;

import lombok.*;

import java.util.Set;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserRoleAssignmentDTO {
    private Long userId;
    private Set<Long> roleIds;
}
