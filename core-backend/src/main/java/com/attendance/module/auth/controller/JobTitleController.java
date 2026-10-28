package com.attendance.module.auth.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.auth.dto.JobTitleDTO;
import com.attendance.module.auth.service.JobTitleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/job-titles")
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
@RequiredArgsConstructor
@Tag(name = "Job Title Management", description = "APIs quản lý danh mục chức danh & vị trí công việc doanh nghiệp")
public class JobTitleController {

    private final JobTitleService jobTitleService;

    @GetMapping
    @Operation(summary = "Lấy danh sách chức danh & vị trí công việc (hỗ trợ lọc activeOnly)")
    public ResponseEntity<ApiResponse<List<JobTitleDTO.Response>>> getJobTitles(
            @RequestParam(name = "activeOnly", defaultValue = "false") boolean activeOnly) {
        List<JobTitleDTO.Response> list = activeOnly ? jobTitleService.getActiveJobTitles() : jobTitleService.getAllJobTitles();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách chức danh thành công", list));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Lấy chi tiết chức danh theo ID")
    public ResponseEntity<ApiResponse<JobTitleDTO.Response>> getJobTitleById(@PathVariable("id") Long id) {
        JobTitleDTO.Response item = jobTitleService.getJobTitleById(id);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết chức danh thành công", item));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('role:manage')")
    @Operation(summary = "Tạo mới chức danh / vị trí công việc (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<JobTitleDTO.Response>> createJobTitle(
            @Valid @RequestBody JobTitleDTO.Request request) {
        JobTitleDTO.Response created = jobTitleService.createJobTitle(request);
        return ResponseEntity.ok(ApiResponse.success("Tạo chức danh thành công", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('role:manage')")
    @Operation(summary = "Cập nhật thông tin chức danh / vị trí công việc (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<JobTitleDTO.Response>> updateJobTitle(
            @PathVariable("id") Long id,
            @Valid @RequestBody JobTitleDTO.Request request) {
        JobTitleDTO.Response updated = jobTitleService.updateJobTitle(id, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật chức danh thành công", updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('role:manage')")
    @Operation(summary = "Xóa chức danh / vị trí công việc (Chỉ ADMIN)")
    public ResponseEntity<ApiResponse<Void>> deleteJobTitle(@PathVariable("id") Long id) {
        jobTitleService.deleteJobTitle(id);
        return ResponseEntity.ok(ApiResponse.success("Xóa chức danh thành công", null));
    }
}
