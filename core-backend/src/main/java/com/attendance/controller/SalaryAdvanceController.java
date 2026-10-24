package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.SalaryAdvanceRequestDTO;
import com.attendance.dto.SalaryAdvanceResponseDTO;
import com.attendance.model.User;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.SalaryAdvanceService;
import com.attendance.service.DataScopeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/salary-advances")
@RequiredArgsConstructor
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
public class SalaryAdvanceController {

    private final SalaryAdvanceService salaryAdvanceService;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('payroll:read_all', 'payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<List<SalaryAdvanceResponseDTO>>> getAdvances(
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year
    ) {
        User currentUser = authenticatedUserService.getCurrentUser();
        int targetMonth = month != null ? month : LocalDate.now().getMonthValue();
        int targetYear = year != null ? year : LocalDate.now().getYear();

        java.util.Set<Long> visible = new java.util.LinkedHashSet<>();
        visible.addAll(dataScopeService.visibleUserIds("payroll:read_all"));
        visible.addAll(dataScopeService.visibleUserIds("payroll:adjustment_create"));
        List<SalaryAdvanceResponseDTO> data = salaryAdvanceService.getAdvancesByMonthAndYear(
                1L, targetMonth, targetYear, visible);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tạm ứng lương thành công!", data));
    }

    @GetMapping("/my")
    public ResponseEntity<ApiResponse<List<SalaryAdvanceResponseDTO>>> getMyAdvances() {
        User currentUser = authenticatedUserService.getCurrentUser();
        List<SalaryAdvanceResponseDTO> data = salaryAdvanceService.getMyAdvances(
                1L,
                currentUser.getId()
        );
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tạm ứng cá nhân thành công!", data));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> createAdvance(
            @Valid @RequestBody SalaryAdvanceRequestDTO request
    ) {
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO created = salaryAdvanceService.createAdvance(currentUser, request);
        return ResponseEntity.ok(ApiResponse.success("Tạo yêu cầu tạm ứng lương thành công!", created));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> approveAdvance(@PathVariable Long id) {
        requireAdvanceScope(id);
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO approved = salaryAdvanceService.approveAdvance(id, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Phê duyệt đơn tạm ứng thành công!", approved));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> rejectAdvance(@PathVariable Long id) {
        requireAdvanceScope(id);
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO rejected = salaryAdvanceService.rejectAdvance(id, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối đơn tạm ứng!", rejected));
    }

    private void requireAdvanceScope(Long advanceId) {
        Long targetId = salaryAdvanceService.getUserId(advanceId);
        if (!dataScopeService.canAccessUser(targetId, "payroll:adjustment_create")) {
            throw new com.attendance.exception.AppException(
                    com.attendance.enums.ErrorCode.AUTH_FORBIDDEN, "Không có quyền duyệt tạm ứng của nhân viên này");
        }
    }
}
