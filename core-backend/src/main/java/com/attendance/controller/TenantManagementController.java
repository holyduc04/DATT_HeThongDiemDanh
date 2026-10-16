package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.CreateTenantRequestDTO;
import com.attendance.dto.TenantResponseDTO;
import com.attendance.dto.UpdateTenantRequestDTO;
import com.attendance.dto.UpdateTenantStatusRequestDTO;
import com.attendance.model.User;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.TenantManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/system/tenants")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
public class TenantManagementController {

    private final TenantManagementService tenantManagementService;
    private final AuthenticatedUserService authenticatedUserService;

    @GetMapping
    @PreAuthorize("denyAll()")
    public ResponseEntity<ApiResponse<Page<TenantResponseDTO>>> getAllTenants(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String search) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        Page<TenantResponseDTO> tenants = tenantManagementService.getAllTenants(pageable, search);
        return ResponseEntity.ok(ApiResponse.success(tenants));
    }

    @GetMapping("/{id}")
    @PreAuthorize("denyAll()")
    public ResponseEntity<ApiResponse<TenantResponseDTO>> getTenantById(@PathVariable Long id) {
        TenantResponseDTO tenant = tenantManagementService.getTenantById(id);
        return ResponseEntity.ok(ApiResponse.success(tenant));
    }

    @PostMapping
    @PreAuthorize("denyAll()")
    public ResponseEntity<ApiResponse<TenantResponseDTO>> createTenant(@Valid @RequestBody CreateTenantRequestDTO request) {
        User currentUser = authenticatedUserService.getCurrentUser();
        TenantResponseDTO response = tenantManagementService.createTenant(request, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Khởi tạo doanh nghiệp thành công", response));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("denyAll()")
    public ResponseEntity<ApiResponse<TenantResponseDTO>> updateTenantStatus(
            @PathVariable Long id,
            @RequestBody(required = false) UpdateTenantStatusRequestDTO request,
            @RequestParam(required = false) String status) {
        String targetStatus = (request != null && request.getStatus() != null) ? request.getStatus() : status;
        User currentUser = authenticatedUserService.getCurrentUser();
        TenantResponseDTO response = tenantManagementService.updateTenantStatus(id, targetStatus, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật trạng thái doanh nghiệp thành công", response));
    }

    @PutMapping("/{id}")
    @PreAuthorize("denyAll()")
    public ResponseEntity<ApiResponse<TenantResponseDTO>> updateTenant(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTenantRequestDTO request) {
        User currentUser = authenticatedUserService.getCurrentUser();
        TenantResponseDTO response = tenantManagementService.updateTenant(id, request, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật thông tin doanh nghiệp thành công", response));
    }
}
