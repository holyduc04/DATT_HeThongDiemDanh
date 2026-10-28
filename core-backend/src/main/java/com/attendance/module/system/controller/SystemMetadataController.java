package com.attendance.module.system.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.dto.SystemMetadataDTO;
import com.attendance.module.system.service.SystemMetadataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/metadata")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "System Metadata Management", description = "APIs quản lý cấu hình tham số hệ thống & metadata tập trung")
public class SystemMetadataController {

    private final SystemMetadataService metadataService;

    @GetMapping
    @Operation(summary = "Lấy toàn bộ danh sách tham số cấu hình hệ thống")
    public ResponseEntity<ApiResponse<List<SystemMetadataDTO.Response>>> getAllMetadata() {
        List<SystemMetadataDTO.Response> list = metadataService.getAllMetadata();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tham số hệ thống thành công", list));
    }

    @GetMapping("/grouped")
    @Operation(summary = "Lấy danh sách tham số cấu hình gom nhóm theo phân hệ (AI, Điểm danh, Lương, GPS...)")
    public ResponseEntity<ApiResponse<Map<String, List<SystemMetadataDTO.Response>>>> getGroupedMetadata() {
        Map<String, List<SystemMetadataDTO.Response>> grouped = metadataService.getAllGrouped();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tham số gom nhóm thành công", grouped));
    }

    @GetMapping("/group/{group}")
    @Operation(summary = "Lấy danh sách tham số cấu hình theo mã nhóm")
    public ResponseEntity<ApiResponse<List<SystemMetadataDTO.Response>>> getMetadataByGroup(@PathVariable("group") String group) {
        List<SystemMetadataDTO.Response> list = metadataService.getMetadataByGroup(group);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tham số theo nhóm thành công", list));
    }

    @GetMapping("/{key}")
    @Operation(summary = "Lấy chi tiết một tham số cấu hình theo mã key")
    public ResponseEntity<ApiResponse<SystemMetadataDTO.Response>> getMetadataByKey(@PathVariable("key") String key) {
        SystemMetadataDTO.Response item = metadataService.getMetadataByKey(key);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết tham số thành công", item));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:config')")
    @Operation(summary = "Cập nhật giá trị một tham số cấu hình hệ thống (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<SystemMetadataDTO.Response>> updateMetadata(
            @Valid @RequestBody SystemMetadataDTO.UpdateRequest request) {
        SystemMetadataDTO.Response updated = metadataService.updateMetadata(request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật tham số hệ thống thành công", updated));
    }

    @PutMapping("/bulk")
    @PreAuthorize("hasAuthority('system:config')")
    @Operation(summary = "Cập nhật hàng loạt tham số cấu hình hệ thống cùng lúc (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<List<SystemMetadataDTO.Response>>> bulkUpdateMetadata(
            @Valid @RequestBody SystemMetadataDTO.BulkUpdateRequest request) {
        List<SystemMetadataDTO.Response> updatedList = metadataService.bulkUpdate(request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật hàng loạt tham số thành công", updatedList));
    }
}
