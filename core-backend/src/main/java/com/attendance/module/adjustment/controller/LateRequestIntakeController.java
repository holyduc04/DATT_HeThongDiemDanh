package com.attendance.module.adjustment.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/timesheets/late-requests")
@RequiredArgsConstructor
public class LateRequestIntakeController {
    private final LateRequestIntakeService service;
    private final AuthenticatedUserService currentUser;

    public record Rejection(String reason) { }

    @PostMapping
    @Operation(summary = "Gửi hồ sơ tiếp nhận đơn đến muộn sau chi lương",
            description = "Chỉ LEAVE/OVERTIME hoặc ATTENDANCE_CORRECTION của chính tài khoản; "
                    + "OT qua ranh giới tháng bị từ chối vì cần điều chỉnh hai kỳ công/lương.")
    @PreAuthorize("hasAnyAuthority('leave:submit', 'leave:submit_own', 'correction:submit')")
    public ResponseEntity<ApiResponse<LateRequestIntakeService.Intake>> request(
            @Valid @RequestBody LateRequestIntakeService.CreateRequest body) {
        return ResponseEntity.ok(ApiResponse.success(service.request(body, currentUser.getCurrentUser())));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<LateRequestIntakeService.Intake>>> list() {
        return ResponseEntity.ok(ApiResponse.success(service.listVisible(currentUser.getCurrentUser())));
    }

    @PostMapping("/{id}/authorize")
    @PreAuthorize("hasAuthority('timesheet:unlock')")
    public ResponseEntity<ApiResponse<LateRequestIntakeService.Intake>> authorize(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.authorize(id, currentUser.getCurrentUser())));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('timesheet:unlock')")
    public ResponseEntity<ApiResponse<LateRequestIntakeService.Intake>> reject(
            @PathVariable Long id, @Valid @RequestBody Rejection body) {
        return ResponseEntity.ok(ApiResponse.success(service.reject(id, body.reason(), currentUser.getCurrentUser())));
    }
}
