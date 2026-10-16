package com.attendance.controller;

import com.attendance.dto.ApiResponse;
import com.attendance.dto.SalaryAdvanceRequestDTO;
import com.attendance.dto.SalaryAdvanceResponseDTO;
import com.attendance.model.User;
import com.attendance.service.AuthenticatedUserService;
import com.attendance.service.SalaryAdvanceService;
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

    @GetMapping
    @PreAuthorize("hasAuthority('payroll:read_all')")
    public ResponseEntity<ApiResponse<List<SalaryAdvanceResponseDTO>>> getAdvances(
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year
    ) {
        User currentUser = authenticatedUserService.getCurrentUser();
        int targetMonth = month != null ? month : LocalDate.now().getMonthValue();
        int targetYear = year != null ? year : LocalDate.now().getYear();

        List<SalaryAdvanceResponseDTO> data = salaryAdvanceService.getAdvancesByMonthAndYear(
                currentUser.getTenantId() != null ? currentUser.getTenantId() : 1L,
                targetMonth,
                targetYear
        );
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tạm ứng lương thành công!", data));
    }

    @GetMapping("/my")
    public ResponseEntity<ApiResponse<List<SalaryAdvanceResponseDTO>>> getMyAdvances() {
        User currentUser = authenticatedUserService.getCurrentUser();
        List<SalaryAdvanceResponseDTO> data = salaryAdvanceService.getMyAdvances(
                currentUser.getTenantId() != null ? currentUser.getTenantId() : 1L,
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
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO approved = salaryAdvanceService.approveAdvance(id, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Phê duyệt đơn tạm ứng thành công!", approved));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('payroll:adjustment_create')")
    public ResponseEntity<ApiResponse<SalaryAdvanceResponseDTO>> rejectAdvance(@PathVariable Long id) {
        User currentUser = authenticatedUserService.getCurrentUser();
        SalaryAdvanceResponseDTO rejected = salaryAdvanceService.rejectAdvance(id, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối đơn tạm ứng!", rejected));
    }
}
