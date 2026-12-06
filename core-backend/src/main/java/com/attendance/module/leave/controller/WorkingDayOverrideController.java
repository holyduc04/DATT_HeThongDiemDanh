package com.attendance.module.leave.controller;

import com.attendance.module.leave.service.WorkingDayOverrideService;
import com.attendance.module.leave.service.WorkingDayOverrideService.WorkingDayOverrideResponse;
import com.attendance.module.system.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/working-day-overrides")
@RequiredArgsConstructor
@Tag(name = "Working Day Overrides", description = "Quản lý lịch đi làm bù Thứ 7 và ngày nghỉ hoán đổi trong module Lịch làm việc")
public class WorkingDayOverrideController {

    private final WorkingDayOverrideService overrideService;

    @Data
    public static class UpsertRequest {
        private LocalDate workDate;
        private Boolean isWorkingDay = true;
        private String reason;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('schedule:read', 'schedule:assign', 'policy:read')")
    @Operation(summary = "Danh sách ngày đi làm bù Thứ 7 / nghỉ hoán đổi")
    public ResponseEntity<ApiResponse<List<WorkingDayOverrideResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success(overrideService.listAll()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('schedule:assign')")
    @Operation(summary = "Thêm hoặc cập nhật ngày làm bù Thứ 7 / nghỉ hoán đổi")
    public ResponseEntity<ApiResponse<WorkingDayOverrideResponse>> upsert(@RequestBody UpsertRequest request) {
        WorkingDayOverrideResponse saved = overrideService.upsertManual(
                request.getWorkDate(),
                request.getIsWorkingDay(),
                request.getReason()
        );
        return ResponseEntity.ok(ApiResponse.success(saved));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('schedule:assign')")
    @Operation(summary = "Xóa ngày điều chỉnh lịch làm việc")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        overrideService.deleteById(id);
        return ResponseEntity.ok(ApiResponse.successMessage("Đã xóa ngày điều chỉnh lịch làm việc"));
    }
}
