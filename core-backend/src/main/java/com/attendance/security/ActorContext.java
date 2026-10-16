package com.attendance.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActorContext {
    private Long accountId;
    private Long tenantId;
    private String roleCode;
    private Long departmentId;
    private Long branchId;
    private Long permissionRevision;
    private boolean isPlatform;
}
