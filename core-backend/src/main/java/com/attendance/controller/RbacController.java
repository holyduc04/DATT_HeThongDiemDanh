package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.PermissionDTO;
import com.attendance.dto.RoleDTO;
import com.attendance.dto.RoleRequestDTO;
import com.attendance.dto.UserRoleAssignmentDTO;
import com.attendance.model.User;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.DataScopeService;
import com.attendance.service.RbacService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class RbacController {

    private final RbacService rbacService;
    private final DataScopeService dataScopeService;
    private final AuthenticatedUserService authenticatedUserService;

    @GetMapping("/permissions")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<List<PermissionDTO>>> getAllPermissions() {
        return ResponseEntity.ok(ApiResponse.success(rbacService.getAllPermissions()));
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<List<RoleDTO>>> getRoles() {
        Long tenantId = dataScopeService.currentTenantId();
        return ResponseEntity.ok(ApiResponse.success(rbacService.getRolesByTenant(tenantId)));
    }

    @GetMapping("/roles/{id}")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<RoleDTO>> getRoleById(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        return ResponseEntity.ok(ApiResponse.success(rbacService.getRoleById(tenantId, id)));
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<RoleDTO>> createRole(@RequestBody RoleRequestDTO request) {
        Long tenantId = dataScopeService.currentTenantId();
        User actor = authenticatedUserService.getCurrentUser();
        RoleDTO created = rbacService.createRole(tenantId, request, actor);
        return ResponseEntity.ok(ApiResponse.success("Tạo vai trò thành công!", created));
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<RoleDTO>> updateRole(
            @PathVariable Long id,
            @RequestBody RoleRequestDTO request) {
        Long tenantId = dataScopeService.currentTenantId();
        User actor = authenticatedUserService.getCurrentUser();
        RoleDTO updated = rbacService.updateRole(tenantId, id, request, actor);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật vai trò thành công!", updated));
    }

    @DeleteMapping("/roles/{id}")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteRole(@PathVariable Long id) {
        Long tenantId = dataScopeService.currentTenantId();
        User actor = authenticatedUserService.getCurrentUser();
        rbacService.deleteRole(tenantId, id, actor);
        return ResponseEntity.ok(ApiResponse.successMessage("Xóa vai trò thành công!"));
    }

    @PostMapping("/users/{id}/roles")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> assignRoles(
            @PathVariable Long id,
            @RequestBody UserRoleAssignmentDTO request) {
        Long tenantId = dataScopeService.currentTenantId();
        User actor = authenticatedUserService.getCurrentUser();
        rbacService.assignRolesToUser(tenantId, id, request.getRoleIds(), actor);
        return ResponseEntity.ok(ApiResponse.successMessage("Phân vai trò cho người dùng thành công!"));
    }

    @GetMapping("/job-titles/{id}/permissions")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<Set<String>>> getJobTitlePermissions(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(rbacService.getJobTitlePermissions(id)));
    }

    @PutMapping("/job-titles/{id}/permissions")
    @PreAuthorize("hasAnyAuthority('role:manage', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<Set<String>>> updateJobTitlePermissions(
            @PathVariable Long id,
            @RequestBody Set<String> permissionCodes) {
        User actor = authenticatedUserService.getCurrentUser();
        Set<String> updated = rbacService.updateJobTitlePermissions(id, permissionCodes, actor);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật quyền cho chức danh thành công!", updated));
    }
}
