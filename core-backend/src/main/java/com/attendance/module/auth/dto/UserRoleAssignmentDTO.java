package com.attendance.module.auth.dto;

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
    /** Appointment level: 0 for intern/staff/admin, 1 for manager/branch director, 2 for CEO. */
    private Integer roleLevel;
}
