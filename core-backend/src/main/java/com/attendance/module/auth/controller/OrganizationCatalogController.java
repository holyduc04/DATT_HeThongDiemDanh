package com.attendance.module.auth.controller;

import com.attendance.module.auth.dto.OrganizationCatalogDTO;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.system.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organization")
@RequiredArgsConstructor
@Tag(name = "Organization Catalog", description = "Danh mục cơ cấu tổ chức tối thiểu")
public class OrganizationCatalogController {
    private final BranchRepository branchRepository;
    private final DepartmentRepository departmentRepository;

    @GetMapping("/catalog")
    @PreAuthorize("hasAnyAuthority('org:read', 'org:write', 'user:read', 'user:read_core', 'user:onboard', 'user:create', 'contract:salary_read', 'insurance:enrollment_manage', 'payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:approve', 'timesheet:read_locked')")
    @Transactional(readOnly = true)
    @Operation(summary = "Lấy ID, tên và quan hệ cha của chi nhánh, phòng ban")
    public ResponseEntity<ApiResponse<OrganizationCatalogDTO>> getCatalog() {
        var branches = branchRepository.findAll().stream()
                .map(this::branchItem).toList();
        var departments = departmentRepository.findAll().stream()
                .map(this::departmentItem).toList();
        return ResponseEntity.ok(ApiResponse.success("Lấy cơ cấu tổ chức thành công",
                new OrganizationCatalogDTO(branches, departments)));
    }

    private OrganizationCatalogDTO.BranchItem branchItem(Branch branch) {
        return new OrganizationCatalogDTO.BranchItem(branch.getId(), branch.getBranchName(),
                branch.getParent() == null ? null : branch.getParent().getId(), branch.getStatus().value());
    }

    private OrganizationCatalogDTO.DepartmentItem departmentItem(Department department) {
        return new OrganizationCatalogDTO.DepartmentItem(department.getId(), department.getDepartmentName(),
                department.getBranch() == null ? null : department.getBranch().getId(),
                department.getParent() == null ? null : department.getParent().getId(),
                department.getStatus().value(), department.getDomain());
    }
}
