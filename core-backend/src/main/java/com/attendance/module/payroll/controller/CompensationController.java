package com.attendance.module.payroll.controller;

import com.attendance.module.auth.model.Branch;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.payroll.service.CompensationAdministrationService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/compensation")
@RequiredArgsConstructor
@CrossOrigin(origins = "${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:8080}")
public class CompensationController {
    private final CompensationAdministrationService service;
    private final AuthenticatedUserService authenticatedUsers;
    private final DataScopeService dataScope;
    private final UserRepository users;

    public record EmployeeOption(Long id, String fullName) {}
    private static final java.util.Set<String> EMPLOYEE_SELECTOR_PERMISSIONS = java.util.Set.of(
            "contract:salary_read", "contract:salary_propose", "salary:change_approve",
            "insurance:enrollment_manage", "insurance:declaration_approve",
            "payroll:adjustment_create", "salary-advance:create_for_employee");

    @GetMapping("/employees")
    @PreAuthorize("hasAnyAuthority('contract:salary_read', 'contract:salary_propose', 'salary:change_approve', 'insurance:enrollment_manage', 'insurance:declaration_approve', 'payroll:adjustment_create', 'salary-advance:create_for_employee')")
    public ResponseEntity<ApiResponse<List<EmployeeOption>>> employeeOptions(@RequestParam String permission) {
        if (!EMPLOYEE_SELECTOR_PERMISSIONS.contains(permission)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Quyền chọn nhân viên không hợp lệ");
        }
        org.springframework.security.core.Authentication authentication =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getAuthorities().stream()
                .noneMatch(authority -> permission.equals(authority.getAuthority()))) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền chọn nhân viên cho thao tác này");
        }
        java.util.Set<Long> visible = dataScope.visibleUserIds(permission);
        if (visible.isEmpty()) return ResponseEntity.ok(ApiResponse.success(List.of()));
        List<EmployeeOption> options = users.findByIdIn(visible).stream()
                .map(user -> new EmployeeOption(user.getId(), user.getFullName()))
                .sorted(java.util.Comparator.comparing(EmployeeOption::fullName,
                        java.util.Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
        return ResponseEntity.ok(ApiResponse.success(options));
    }

    public record OwnCompensation(List<ContractSalaryVersion> salaryDecisions,
            List<CompensationAdministrationService.AllowanceRuleView> titleAllowances,
            List<CompensationAdministrationService.InsuranceEnrollmentView> insuranceEnrollments,
            List<CompensationAdministrationService.PayrollSlipView> approvedPayrollSlips) {}

    @GetMapping("/me")
    @PreAuthorize("hasAnyAuthority('payroll:read_own', 'compensation:read_own', 'insurance:read_own')")
    public ResponseEntity<ApiResponse<OwnCompensation>> ownCompensation() {
        User user = authenticatedUsers.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success(new OwnCompensation(
                service.salaryHistory(user.getId()),
                service.ownAllowanceHistory(user.getId()),
                service.enrollmentHistory(user.getId()),
                service.approvedPayrollSlips(user.getId()))));
    }

    @GetMapping("/employees/{userId}/salary-decisions")
    @PreAuthorize("hasAnyAuthority('contract:salary_read', 'contract:salary_propose', 'salary:change_approve')")
    public ResponseEntity<ApiResponse<List<ContractSalaryVersion>>> salaryHistory(@PathVariable Long userId) {
        requireAnyScope(userId, "contract:salary_read", "contract:salary_propose", "salary:change_approve");
        return ResponseEntity.ok(ApiResponse.success(service.salaryHistory(userId)));
    }

    @PostMapping("/employees/{userId}/salary-decisions")
    @PreAuthorize("hasAuthority('contract:salary_propose')")
    public ResponseEntity<ApiResponse<ContractSalaryVersion>> proposeSalary(@PathVariable Long userId,
            @RequestBody CompensationAdministrationService.SalaryProposal request) {
        requireScope(userId, "contract:salary_propose");
        return ResponseEntity.ok(ApiResponse.success(service.proposeSalary(userId, request,
                authenticatedUsers.getCurrentUser())));
    }

    @PostMapping("/salary-decisions/{id}/approve")
    @PreAuthorize("hasAuthority('salary:change_approve')")
    public ResponseEntity<ApiResponse<ContractSalaryVersion>> approveSalary(@PathVariable Long id) {
        ContractSalaryVersion version = service.salaryDecision(id);
        requireScope(version.getUserId(), "salary:change_approve");
        return ResponseEntity.ok(ApiResponse.success(service.approveSalary(id,
                authenticatedUsers.getCurrentUser())));
    }

    @GetMapping("/job-titles/{jobTitleId}/allowances")
    @PreAuthorize("hasAnyAuthority('contract:salary_read', 'payroll:read_all', 'allowance:policy_approve', 'insurance:enrollment_manage', 'insurance:declaration_approve')")
    public ResponseEntity<ApiResponse<List<CompensationAdministrationService.AllowanceRuleView>>> allowances(@PathVariable Long jobTitleId) {
        return ResponseEntity.ok(ApiResponse.success(service.allowanceHistory(jobTitleId)));
    }

    @PostMapping("/job-titles/allowances")
    @PreAuthorize("hasAuthority('allowance:policy_approve')")
    public ResponseEntity<ApiResponse<Void>> publishAllowance(
            @RequestBody CompensationAdministrationService.AllowancePolicy request) {
        service.publishAllowance(request, authenticatedUsers.getCurrentUser());
        return ResponseEntity.ok(ApiResponse.successMessage("Đã ban hành phụ cấp chức danh"));
    }

    @GetMapping("/insurance-rules")
    @PreAuthorize("hasAnyAuthority('contract:salary_read', 'payroll:read_all', 'insurance:enrollment_manage', 'insurance:declaration_approve')")
    public ResponseEntity<ApiResponse<List<CompensationAdministrationService.InsuranceRuleView>>> insuranceRules() {
        return ResponseEntity.ok(ApiResponse.success(service.insuranceHistory()));
    }

    @GetMapping("/branches/{branchId}/wage-rules")
    @PreAuthorize("hasAnyAuthority('contract:salary_read', 'payroll:read_all', 'insurance:enrollment_manage', 'insurance:declaration_approve')")
    public ResponseEntity<ApiResponse<List<CompensationAdministrationService.BranchWageRuleView>>> branchWageRules(
            @PathVariable Long branchId) {
        return ResponseEntity.ok(ApiResponse.success(service.branchWageHistory(branchId)));
    }

    @GetMapping("/employees/{userId}/insurance-enrollments")
    @PreAuthorize("hasAnyAuthority('contract:salary_read', 'insurance:enrollment_manage', 'insurance:declaration_approve')")
    public ResponseEntity<ApiResponse<List<CompensationAdministrationService.InsuranceEnrollmentView>>> enrollments(
            @PathVariable Long userId) {
        requireAnyScope(userId, "contract:salary_read", "insurance:enrollment_manage", "insurance:declaration_approve");
        return ResponseEntity.ok(ApiResponse.success(service.enrollmentHistory(userId)));
    }

    @PostMapping("/employees/{userId}/insurance-enrollments")
    @PreAuthorize("hasAuthority('insurance:enrollment_manage')")
    public ResponseEntity<ApiResponse<Void>> publishEnrollment(@PathVariable Long userId,
            @RequestBody CompensationAdministrationService.InsuranceEnrollment request) {
        requireScope(userId, "insurance:enrollment_manage");
        if (request == null || !userId.equals(request.userId())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Nhân viên trong yêu cầu không khớp URL");
        }
        service.publishEnrollment(request, authenticatedUsers.getCurrentUser());
        return ResponseEntity.ok(ApiResponse.successMessage("Đã xác lập tham gia bảo hiểm theo hợp đồng"));
    }

    @GetMapping("/employees/{userId}/insurance-declarations")
    @PreAuthorize("hasAnyAuthority('contract:salary_read', 'insurance:declaration_approve')")
    public ResponseEntity<ApiResponse<List<CompensationAdministrationService.InsuranceDeclarationView>>>
            insuranceDeclarations(@PathVariable Long userId, @RequestParam Integer year,
                    @RequestParam Integer month) {
        requireAnyScope(userId, "contract:salary_read", "insurance:declaration_approve");
        return ResponseEntity.ok(ApiResponse.success(service.insuranceDeclarations(userId, year, month)));
    }

    @PostMapping("/employees/{userId}/insurance-declarations")
    @PreAuthorize("hasAuthority('insurance:declaration_approve')")
    public ResponseEntity<ApiResponse<CompensationAdministrationService.InsuranceDeclarationView>>
            declareInsurance(@PathVariable Long userId,
                    @RequestBody CompensationAdministrationService.InsuranceDeclarationRequest request) {
        requireScope(userId, "insurance:declaration_approve");
        return ResponseEntity.ok(ApiResponse.success(service.declareInsuranceMonth(userId, request,
                authenticatedUsers.getCurrentUser())));
    }

    private void requireScope(Long userId, String permission) {
        if (!dataScope.canAccessUser(userId, permission)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN);
        }
    }

    private void requireAnyScope(Long userId, String first, String second) {
        if (!dataScope.canAccessUser(userId, first) && !dataScope.canAccessUser(userId, second)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN);
        }
    }

    private void requireAnyScope(Long userId, String first, String second, String third) {
        if (!dataScope.canAccessUser(userId, first) && !dataScope.canAccessUser(userId, second)
                && !dataScope.canAccessUser(userId, third)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN);
        }
    }
}
