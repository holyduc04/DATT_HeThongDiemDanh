package com.attendance.module.auth.dto;

import java.util.List;

/** Public organization structure, deliberately excluding location settings and people. */
public record OrganizationCatalogDTO(List<BranchItem> branches, List<DepartmentItem> departments) {
    public record BranchItem(Long id, String branchName, Long parentId, String status) {}

    public record DepartmentItem(Long id, String departmentName, Long branchId, Long parentId,
                                 String status, String domain) {}
}
