package com.attendance.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResourceContext {
    private Long tenantId;
    private String resourceKind;
    private Long resourceId;
    private Long ownerUserId;
    private Long departmentId;
    private Long branchId;
}
