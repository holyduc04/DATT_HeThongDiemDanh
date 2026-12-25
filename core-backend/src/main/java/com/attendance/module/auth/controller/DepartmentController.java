package com.attendance.module.auth.controller;

import com.attendance.module.auth.model.Department;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.auth.dto.DepartmentRequestDTO;
import com.attendance.module.auth.dto.DepartmentResponseDTO;
import com.attendance.module.auth.dto.DepartmentMemberResponseDTO;
import com.attendance.module.auth.service.DepartmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/departments")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "Department Management", description = "APIs quản lý danh mục phòng ban & cơ cấu tổ chức doanh nghiệp")
public class DepartmentController {

    private final DepartmentService departmentService;

    @GetMapping
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Lấy danh sách phòng ban (hỗ trợ lọc theo chi nhánh và trạng thái)")
    public ResponseEntity<ApiResponse<List<DepartmentResponseDTO>>> getDepartments(
            @RequestParam(name = "branchId", required = false) Long branchId,
            @RequestParam(name = "activeOnly", defaultValue = "false") boolean activeOnly) {
        List<DepartmentResponseDTO> list;
        if (branchId != null) {
            list = departmentService.getDepartmentsByBranch(branchId);
        } else if (activeOnly) {
            list = departmentService.getActiveDepartments();
        } else {
            list = departmentService.getAllDepartments();
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách phòng ban thành công", list));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Lấy chi tiết phòng ban theo ID")
    public ResponseEntity<ApiResponse<DepartmentResponseDTO>> getDepartmentById(@PathVariable("id") Long id) {
        DepartmentResponseDTO dept = departmentService.getDepartmentById(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết phòng ban thành công", dept));
    }

    @GetMapping("/{id}/members")
    @PreAuthorize("hasAuthority('org:write') and hasAuthority('user:read')")
    @Operation(summary = "Lấy danh sách nhân viên trực thuộc phòng ban")
    public ResponseEntity<ApiResponse<List<DepartmentMemberResponseDTO>>> getDepartmentMembers(@PathVariable("id") Long id) {
        List<DepartmentMemberResponseDTO> members = departmentService.getDepartmentMembers(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thành viên phòng ban thành công", members));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('org:write', 'org:structure_propose')")
    @Operation(summary = "Tạo mới phòng ban (Chỉ ADMIN hoặc LINE_MANAGER)")
    public ResponseEntity<ApiResponse<DepartmentResponseDTO>> createDepartment(
            @Valid @RequestBody DepartmentRequestDTO request) {
        DepartmentResponseDTO created = departmentService.createDepartment(request);
        return ResponseEntity.ok(ApiResponse.success("Tạo mới phòng ban thành công", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('org:write', 'org:structure_propose')")
    @Operation(summary = "Cập nhật thông tin phòng ban (Chỉ ADMIN hoặc LINE_MANAGER)")
    public ResponseEntity<ApiResponse<DepartmentResponseDTO>> updateDepartment(
            @PathVariable("id") Long id,
            @Valid @RequestBody DepartmentRequestDTO request) {
        DepartmentResponseDTO updated = departmentService.updateDepartment(id, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật phòng ban thành công", updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('org:write')")
    @Operation(summary = "Vô hiệu hóa phòng ban (Chuyển sang INACTIVE - Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<Void>> deleteDepartment(@PathVariable("id") Long id) {
        departmentService.deleteDepartment(id);
        return ResponseEntity.ok(ApiResponse.successMessage("Vô hiệu hóa phòng ban thành công"));
    }

    @PostMapping("/{id}/assign-manager")
    @PreAuthorize("hasAuthority('org:structure_approve')")
    @Operation(summary = "Bổ nhiệm trưởng phòng ban (chỉ nhân sự đang trực thuộc phòng ban đó)")
    public ResponseEntity<ApiResponse<DepartmentResponseDTO>> assignManager(
            @PathVariable("id") Long id,
            @RequestParam("userId") Long userId) {
        DepartmentResponseDTO updated = departmentService.assignManager(id, userId);
        return ResponseEntity.ok(ApiResponse.success("Bổ nhiệm trưởng phòng thành công", updated));
    }

    @DeleteMapping("/{id}/manager")
    @PreAuthorize("hasAuthority('org:structure_approve')")
    @Operation(summary = "Miễn nhiệm / gỡ trưởng phòng ban hiện tại")
    public ResponseEntity<ApiResponse<DepartmentResponseDTO>> unassignManager(@PathVariable("id") Long id) {
        DepartmentResponseDTO updated = departmentService.unassignManager(id);
        return ResponseEntity.ok(ApiResponse.success("Đã gỡ trưởng phòng ban thành công", updated));
    }
}