package com.attendance.module.system.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PolicyService {

    private final PolicyRepository policyRepository;
    private final PermissionRepository permissionRepository;
    private final DepartmentRepository departmentRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<PolicyDTO.Response> listVisible(Authentication authentication) {
        User currentUser = authenticatedUserService.getCurrentUser();
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        boolean canManage = canManage(authorities);
        LocalDate today = LocalDate.now();
        return policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc().stream()
                .filter(policy -> isEffective(policy, today))
                .filter(policy -> canView(policy, authorities, currentUser.getDepartmentId()))
                .map(policy -> toResponse(policy, canManage))
                .toList();
    }

    @Transactional(readOnly = true)
    public PolicyDTO.Response getVisible(Long id, Authentication authentication) {
        User currentUser = authenticatedUserService.getCurrentUser();
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        Policy policy = getPolicy(id);
        if (!policy.getIsActive() || !isEffective(policy, LocalDate.now())
                || !canView(policy, authorities, currentUser.getDepartmentId())) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chính sách");
        }
        return toResponse(policy, canManage(authorities));
    }

    @Transactional
    public PolicyDTO.Response create(PolicyDTO.Request request) {
        User actor = authenticatedUserService.getCurrentUser();
        Policy policy = new Policy();
        applyRequest(policy, request);
        policy.setCreatedBy(actor);
        policy.setUpdatedBy(actor);
        Policy saved = policyRepository.save(policy);
        auditLogService.record("CREATE_POLICY", "Policy", saved.getId(), actor,
                null, auditValue(saved));
        return toResponse(saved, true);
    }

    @Transactional
    public PolicyDTO.Response update(Long id, PolicyDTO.Request request) {
        User actor = authenticatedUserService.getCurrentUser();
        Policy policy = getPolicy(id);
        String oldValue = auditValue(policy);
        applyRequest(policy, request);
        policy.setUpdatedBy(actor);
        Policy saved = policyRepository.save(policy);
        auditLogService.record("UPDATE_POLICY", "Policy", saved.getId(), actor,
                oldValue, auditValue(saved));
        return toResponse(saved, true);
    }

    @Transactional
    public void deactivate(Long id) {
        User actor = authenticatedUserService.getCurrentUser();
        Policy policy = getPolicy(id);
        policy.setIsActive(false);
        policy.setUpdatedBy(actor);
        policyRepository.save(policy);
        auditLogService.record("DEACTIVATE_POLICY", "Policy", id, actor,
                auditValue(policy), "active=false");
    }

    @Transactional(readOnly = true)
    public List<PolicyDTO.PermissionOption> permissionOptions() {
        return permissionRepository.findAllByOrderByModuleAscCodeAsc().stream().map(permission -> {
            PolicyDTO.PermissionOption option = new PolicyDTO.PermissionOption();
            option.setCode(permission.getCode());
            option.setName(permission.getName());
            option.setModule(permission.getModule());
            return option;
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<PolicyDTO.DepartmentOption> departmentOptions() {
        return departmentRepository.findByStatus(AccountStatus.ACTIVE).stream().map(department -> {
            PolicyDTO.DepartmentOption option = new PolicyDTO.DepartmentOption();
            option.setId(department.getId());
            option.setName(department.getDepartmentName());
            return option;
        }).toList();
    }

    private void applyRequest(Policy policy, PolicyDTO.Request request) {
        if (request.getEffectiveFrom() != null && request.getEffectiveTo() != null
                && request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu");
        }
        Permission requiredPermission = null;
        Department department = null;
        if (request.getVisibility() == PolicyVisibility.PRIVATE) {
            if (request.getRequiredPermission() == null || request.getRequiredPermission().isBlank()) {
                throw new AppException(ErrorCode.INVALID_REQUEST, "Chính sách riêng tư phải chỉ định quyền được xem");
            }
            requiredPermission = permissionRepository.findByCode(request.getRequiredPermission().trim())
                    .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST, "Quyền xem không tồn tại"));
            if (request.getDepartmentId() != null) {
                department = departmentRepository.findById(request.getDepartmentId())
                        .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST, "Phòng ban không tồn tại"));
            }
        }
        policy.setTitle(request.getTitle().trim());
        policy.setCategory(request.getCategory().trim());
        policy.setSummary(trimToNull(request.getSummary()));
        policy.setContent(request.getContent().trim());
        policy.setVisibility(request.getVisibility());
        policy.setRequiredPermission(requiredPermission);
        policy.setDepartment(department);
        policy.setEffectiveFrom(request.getEffectiveFrom());
        policy.setEffectiveTo(request.getEffectiveTo());
        policy.setIsActive(request.getActive() == null || request.getActive());
    }

    private boolean canView(Policy policy, Set<String> authorities, Long departmentId) {
        if (policy.getVisibility() == PolicyVisibility.PUBLIC) {
            return true;
        }
        if (canManage(authorities)) {
            return true;
        }
        if (policy.getRequiredPermission() == null || !authorities.contains(policy.getRequiredPermission().getCode())) {
            return false;
        }
        return policy.getDepartment() == null || policy.getDepartment().getId().equals(departmentId);
    }

    private boolean canManage(Set<String> authorities) {
        return authorities.contains("policy:manage") || authorities.contains("system:config");
    }

    private boolean isEffective(Policy policy, LocalDate today) {
        return (policy.getEffectiveFrom() == null || !policy.getEffectiveFrom().isAfter(today))
                && (policy.getEffectiveTo() == null || !policy.getEffectiveTo().isBefore(today));
    }

    private Policy getPolicy(Long id) {
        return policyRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chính sách"));
    }

    private PolicyDTO.Response toResponse(Policy policy, boolean includeAccessMetadata) {
        PolicyDTO.Response response = new PolicyDTO.Response();
        response.setId(policy.getId());
        response.setTitle(policy.getTitle());
        response.setCategory(policy.getCategory());
        response.setSummary(policy.getSummary());
        response.setContent(policy.getContent());
        response.setVisibility(policy.getVisibility());
        if (includeAccessMetadata) {
            response.setRequiredPermission(policy.getRequiredPermission() == null ? null : policy.getRequiredPermission().getCode());
            response.setDepartmentId(policy.getDepartment() == null ? null : policy.getDepartment().getId());
            response.setDepartmentName(policy.getDepartment() == null ? null : policy.getDepartment().getDepartmentName());
        }
        response.setEffectiveFrom(policy.getEffectiveFrom());
        response.setEffectiveTo(policy.getEffectiveTo());
        response.setActive(policy.getIsActive());
        return response;
    }

    private String auditValue(Policy policy) {
        return "title=" + policy.getTitle() + ";visibility=" + policy.getVisibility()
                + ";permission=" + (policy.getRequiredPermission() == null ? "" : policy.getRequiredPermission().getCode())
                + ";departmentId=" + (policy.getDepartment() == null ? "" : policy.getDepartment().getId());
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
