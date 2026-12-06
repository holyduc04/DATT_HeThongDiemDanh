package com.attendance.module.auth.controller;

import com.attendance.module.auth.dto.DepartmentResponseDTO;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.service.DepartmentService;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.auth.dto.BranchRequestDTO;
import com.attendance.module.auth.dto.BranchResponseDTO;
import com.attendance.module.auth.service.BranchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/branches")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "Branch Management", description = "APIs quản lý danh mục chi nhánh & kiểm soát vị trí đa cơ sở")
public class BranchController {

    private final BranchService branchService;
    private final com.attendance.module.auth.service.DepartmentService departmentService;

    @GetMapping
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Lấy danh sách chi nhánh (Tất cả hoặc chỉ ACTIVE)")
    public ResponseEntity<ApiResponse<List<BranchResponseDTO>>> getBranches(
            @RequestParam(name = "activeOnly", defaultValue = "false") boolean activeOnly) {
        List<BranchResponseDTO> list = activeOnly ? branchService.getActiveBranches() : branchService.getAllBranches();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách chi nhánh thành công", list));
    }

    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Lấy cây cơ cấu tổ chức phân cấp chi nhánh & đơn vị trực thuộc")
    public ResponseEntity<ApiResponse<List<BranchResponseDTO>>> getBranchTree() {
        List<BranchResponseDTO> tree = branchService.getBranchTree();
        return ResponseEntity.ok(ApiResponse.success("Lấy cây cơ cấu tổ chức chi nhánh thành công", tree));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Lấy chi tiết chi nhánh theo ID")
    public ResponseEntity<ApiResponse<BranchResponseDTO>> getBranchById(@PathVariable("id") Long id) {
        BranchResponseDTO branch = branchService.getBranchById(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết chi nhánh thành công", branch));
    }

    @GetMapping("/{id}/departments")
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Lấy danh sách các phòng ban trực thuộc chi nhánh")
    public ResponseEntity<ApiResponse<List<com.attendance.module.auth.dto.DepartmentResponseDTO>>> getBranchDepartments(
            @PathVariable("id") Long id) {
        branchService.getBranchById(id);
        List<com.attendance.module.auth.dto.DepartmentResponseDTO> list = departmentService.getDepartmentsByBranch(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách phòng ban trực thuộc chi nhánh thành công", list));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Tạo mới chi nhánh doanh nghiệp (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<BranchResponseDTO>> createBranch(@jakarta.validation.Valid @RequestBody BranchRequestDTO request) {
        BranchResponseDTO created = branchService.createBranch(request);
        return ResponseEntity.ok(ApiResponse.success("Tạo mới chi nhánh thành công", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Cập nhật thông tin chi nhánh (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<BranchResponseDTO>> updateBranch(
            @PathVariable("id") Long id,
            @jakarta.validation.Valid @RequestBody BranchRequestDTO request) {
        BranchResponseDTO updated = branchService.updateBranch(id, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật chi nhánh thành công", updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Vô hiệu hóa chi nhánh (Chuyển sang INACTIVE)")
    public ResponseEntity<ApiResponse<Void>> deleteBranch(@PathVariable("id") Long id) {
        branchService.deleteBranch(id);
        return ResponseEntity.ok(ApiResponse.successMessage("Vô hiệu hóa chi nhánh thành công"));
    }
}
