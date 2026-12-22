package com.attendance.module.leave.controller;

import com.attendance.module.leave.service.WorkingDayOverrideService;
import com.attendance.module.leave.service.WorkingDayOverrideService.ComposableRuleCommand;
import com.attendance.module.leave.service.WorkingDayOverrideService.WorkingDayOverrideResponse;
import com.attendance.module.system.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/working-day-overrides")
@RequiredArgsConstructor
@Tag(name = "Working Day Overrides", description = "Quản lý ngoại lệ lịch làm việc (làm bù, nghỉ hoán đổi, ngừng việc, điều chỉnh khung giờ, miễn GPS) theo phạm vi")
public class WorkingDayOverrideController {

    private final WorkingDayOverrideService overrideService;

    @Data
    public static class UpsertRequest {
        private Long id;
        private LocalDate workDate;
        private LocalDate endDate;
        private Boolean isWorkingDay = true;
        private String reason;
        private Long branchId;
        private Long departmentId;
        private Long shiftId;
        private LocalTime overrideStartTime;
        private LocalTime overrideEndTime;
        private Boolean countsInNominalWorkdays;
        private BigDecimal excusePayRate;
        private Boolean exemptAnnualLeave;
        private String otDayType;
        private Boolean waiveLate;
        private Boolean waiveEarlyLeave;
        private Boolean allowRemoteWithoutGps;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('schedule:read', 'schedule:assign', 'policy:read')")
    @Operation(summary = "Danh sách ngoại lệ lịch làm việc trong phạm vi được xem")
    public ResponseEntity<ApiResponse<List<WorkingDayOverrideResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success(overrideService.listAll()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('schedule:assign')")
    @Operation(summary = "Thêm hoặc cập nhật ngoại lệ lịch làm việc (hỗ trợ đầy đủ quy tắc tổ hợp V121)")
    public ResponseEntity<ApiResponse<WorkingDayOverrideResponse>> upsert(@RequestBody UpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.success(overrideService.upsertRule(toCommand(request.getId(), request))));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('schedule:assign')")
    @Operation(summary = "Cập nhật ngoại lệ lịch làm việc theo ID")
    public ResponseEntity<ApiResponse<WorkingDayOverrideResponse>> update(
            @PathVariable Long id,
            @RequestBody UpsertRequest request) {
        return ResponseEntity.ok(ApiResponse.success(overrideService.upsertRule(toCommand(id, request))));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('schedule:assign')")
    @Operation(summary = "Xóa ngoại lệ lịch làm việc (chặn nếu thuộc kỳ công đã khóa hoặc ngoài phạm vi quyền)")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        overrideService.deleteById(id);
        return ResponseEntity.ok(ApiResponse.successMessage("Đã xóa ngày điều chỉnh lịch làm việc"));
    }

    private ComposableRuleCommand toCommand(Long id, UpsertRequest req) {
        return new ComposableRuleCommand(
                id,
                req.getWorkDate(),
                req.getEndDate(),
                req.getIsWorkingDay(),
                req.getReason(),
                req.getBranchId(),
                req.getDepartmentId(),
                req.getShiftId(),
                req.getOverrideStartTime(),
                req.getOverrideEndTime(),
                req.getCountsInNominalWorkdays(),
                req.getExcusePayRate(),
                req.getExemptAnnualLeave(),
                req.getOtDayType(),
                req.getWaiveLate(),
                req.getWaiveEarlyLeave(),
                req.getAllowRemoteWithoutGps()
        );
    }
}
