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

    @GetMapping("/live-parameters")
    @PreAuthorize("hasAuthority('policy:read')")
    @Operation(summary = "Lấy thông số vận hành đang áp dụng hiện tại từ hệ thống")
    public ResponseEntity<ApiResponse<PolicyDTO.LiveParametersResponse>> liveParameters() {
        return ResponseEntity.ok(ApiResponse.success(policyService.getLiveParameters()));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('policy:read')")
    @Operation(summary = "Xem chi tiết chính sách trong phạm vi được cấp quyền")
    public ResponseEntity<ApiResponse<PolicyDTO.Response>> get(@PathVariable Long id, Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(policyService.getVisible(id, authentication)));
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Lấy danh sách quyền để giới hạn chính sách riêng tư")
    public ResponseEntity<ApiResponse<List<PolicyDTO.PermissionOption>>> permissions() {
        return ResponseEntity.ok(ApiResponse.success(policyService.permissionOptions()));
    }

    @GetMapping("/departments")
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Lấy danh sách phòng ban để giới hạn phạm vi chính sách riêng tư")
    public ResponseEntity<ApiResponse<List<PolicyDTO.DepartmentOption>>> departments() {
        return ResponseEntity.ok(ApiResponse.success(policyService.departmentOptions()));
    }

    @PostMapping(value = "/upload-document", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Tải lên tài liệu chính sách (PDF/DOCX) và tự động bóc tách nội dung")
    public ResponseEntity<ApiResponse<PolicyDTO.DocumentUploadResponse>> uploadDocument(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.success(policyService.uploadDocument(file)));
    }

    @PostMapping("/extract-parameters")
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Phân tích nội dung văn bản để tự động trích xuất các tham số vận hành và lịch đề xuất")
    public ResponseEntity<ApiResponse<PolicyDTO.ExtractParametersResponse>> extractParameters(
            @Valid @RequestBody PolicyDTO.ExtractParametersRequest request) {
        return ResponseEntity.ok(ApiResponse.success(policyService.extractParametersFromRequest(request)));
    }

    @PostMapping("/preview-schedule-sync")
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Xem trước tác động đồng bộ lịch làm việc, ca mặc định và phép năm trước khi lưu thông báo")
    public ResponseEntity<ApiResponse<PolicyDTO.ScheduleSyncSummary>> previewScheduleSync(
            @RequestBody PolicyDTO.ScheduleSyncPreviewRequest request) {
        return ResponseEntity.ok(ApiResponse.success(policyService.previewScheduleSync(request)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Tạo chính sách")
    public ResponseEntity<ApiResponse<PolicyDTO.Response>> create(@Valid @RequestBody PolicyDTO.Request request) {
        return ResponseEntity.ok(ApiResponse.success(policyService.create(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Cập nhật chính sách")
    public ResponseEntity<ApiResponse<PolicyDTO.Response>> update(
            @PathVariable Long id, @Valid @RequestBody PolicyDTO.Request request) {
        return ResponseEntity.ok(ApiResponse.success(policyService.update(id, request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('policy:manage')")
    @Operation(summary = "Ngừng áp dụng chính sách")
    public ResponseEntity<ApiResponse<Void>> deactivate(@PathVariable Long id) {
        policyService.deactivate(id);
        return ResponseEntity.ok(ApiResponse.successMessage("Đã ngừng áp dụng chính sách"));
    }
}
