package com.attendance.module.leave.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.leave.dto.LeaveTypeDTO;
import com.attendance.module.leave.service.LeaveTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/leave-types")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "Leave Type Management", description = "APIs quản lý danh mục chính sách & loại nghỉ phép")
public class LeaveTypeController {

    private final LeaveTypeService leaveTypeService;

    @GetMapping
    @Operation(summary = "Lấy danh sách các loại nghỉ phép (hỗ trợ lọc activeOnly)")
    public ResponseEntity<ApiResponse<List<LeaveTypeDTO.Response>>> getLeaveTypes(
            @RequestParam(name = "activeOnly", defaultValue = "false") boolean activeOnly) {
        List<LeaveTypeDTO.Response> list = activeOnly ? leaveTypeService.getActiveLeaveTypes() : leaveTypeService.getAllLeaveTypes();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách loại nghỉ phép thành công", list));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Lấy chi tiết loại nghỉ phép theo ID")
    public ResponseEntity<ApiResponse<LeaveTypeDTO.Response>> getLeaveTypeById(@PathVariable("id") Long id) {
        LeaveTypeDTO.Response item = leaveTypeService.getLeaveTypeById(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết loại nghỉ phép thành công", item));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('leave:policy_manage')")
    @Operation(summary = "Thêm mới loại nghỉ phép (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<LeaveTypeDTO.Response>> createLeaveType(
            @Valid @RequestBody LeaveTypeDTO.Request request) {
        LeaveTypeDTO.Response created = leaveTypeService.createLeaveType(request);
        return ResponseEntity.ok(ApiResponse.success("Tạo loại nghỉ phép thành công", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('leave:policy_manage')")
    @Operation(summary = "Cập nhật loại nghỉ phép (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<LeaveTypeDTO.Response>> updateLeaveType(
            @PathVariable("id") Long id,
            @Valid @RequestBody LeaveTypeDTO.Request request) {
        LeaveTypeDTO.Response updated = leaveTypeService.updateLeaveType(id, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật loại nghỉ phép thành công", updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('leave:policy_manage')")
    @Operation(summary = "Xóa loại nghỉ phép (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<Void>> deleteLeaveType(@PathVariable("id") Long id) {
        leaveTypeService.deleteLeaveType(id);
        return ResponseEntity.ok(ApiResponse.success("Xóa loại nghỉ phép thành công", null));
    }
}
