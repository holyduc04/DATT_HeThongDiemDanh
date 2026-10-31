package com.attendance.module.system.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.service.PolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/policies")
@RequiredArgsConstructor
@Tag(name = "Policy Catalog", description = "Danh mục chính sách công khai và giới hạn theo quyền")
public class PolicyController {

    private final PolicyService policyService;

    @GetMapping
    @PreAuthorize("hasAuthority('policy:read')")
    @Operation(summary = "Lấy chính sách đang hiệu lực trong phạm vi người dùng được xem")
    public ResponseEntity<ApiResponse<List<PolicyDTO.Response>>> list(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(policyService.listVisible(authentication)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('policy:read')")
    @Operation(summary = "Xem chi tiết chính sách trong phạm vi được cấp quyền")
    public ResponseEntity<ApiResponse<PolicyDTO.Response>> get(@PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(policyService.getVisible(id, authentication)));
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAnyAuthority('policy:manage', 'system:config')")
    @Operation(summary = "Lấy danh sách quyền để giới hạn chính sách riêng tư")
    public ResponseEntity<ApiResponse<List<PolicyDTO.PermissionOption>>> permissions() {
        return ResponseEntity.ok(ApiResponse.success(policyService.permissionOptions()));
    }

    @GetMapping("/departments")
    @PreAuthorize("hasAnyAuthority('policy:manage', 'system:config')")
    @Operation(summary = "Lấy danh sách phòng ban để giới hạn phạm vi chính sách riêng tư")
    public ResponseEntity<ApiResponse<List<PolicyDTO.DepartmentOption>>> departments() {
        return ResponseEntity.ok(ApiResponse.success(policyService.departmentOptions()));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('policy:manage', 'system:config')")
    @Operation(summary = "Tạo chính sách")
    public ResponseEntity<ApiResponse<PolicyDTO.Response>> create(@Valid @RequestBody PolicyDTO.Request request) {
        return ResponseEntity.ok(ApiResponse.success(policyService.create(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('policy:manage', 'system:config')")
    @Operation(summary = "Cập nhật chính sách")
    public ResponseEntity<ApiResponse<PolicyDTO.Response>> update(
            @PathVariable Long id, @Valid @RequestBody PolicyDTO.Request request) {
        return ResponseEntity.ok(ApiResponse.success(policyService.update(id, request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('policy:manage', 'system:config')")
    @Operation(summary = "Ngừng áp dụng chính sách")
    public ResponseEntity<ApiResponse<Void>> deactivate(@PathVariable Long id) {
        policyService.deactivate(id);
        return ResponseEntity.ok(ApiResponse.successMessage("Đã ngừng áp dụng chính sách"));
    }
}
