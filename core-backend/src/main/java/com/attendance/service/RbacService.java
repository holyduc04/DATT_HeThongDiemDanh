package com.attendance.service;

import com.attendance.dto.PermissionDTO;
import com.attendance.dto.RoleDTO;
import com.attendance.dto.RoleRequestDTO;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.JobTitle;
import com.attendance.model.Permission;
import com.attendance.model.SystemRole;
import com.attendance.model.User;
import com.attendance.model.UserRole;
import com.attendance.repository.JobTitleRepository;
import com.attendance.repository.PermissionRepository;
import com.attendance.repository.SystemRoleRepository;
import com.attendance.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RbacService {

    private final PermissionRepository permissionRepository;
    private final SystemRoleRepository systemRoleRepository;
    private final JobTitleRepository jobTitleRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public Set<String> getPermissionsForUser(User user) {
        if (user == null) {
            return Collections.emptySet();
        }

        Set<String> permissions = new HashSet<>();

        // 1. Tự động thừa kế quyền hạn từ Chức danh nghề nghiệp (Job Title Permissions)
        if (user.getJobTitleEntity() != null && user.getJobTitleEntity().getId() != null) {
            jobTitleRepository.findByIdWithPermissions(user.getJobTitleEntity().getId()).ifPresent(jt -> {
                if (jt.getPermissions() != null) {
                    for (Permission p : jt.getPermissions()) {
                        permissions.add(p.getCode());
                    }
                }
            });
        }

        // 2. Thừa kế quyền hạn từ các Vai trò kỹ thuật / Vai trò kiêm nhiệm (System Roles)
        if (user.getSystemRoles() != null && !user.getSystemRoles().isEmpty()) {
            for (SystemRole role : user.getSystemRoles()) {
                if (role.getPermissions() != null) {
                    for (Permission p : role.getPermissions()) {
                        permissions.add(p.getCode());
                    }
                }
            }
        }

        // 3. Fallback: nếu user chưa có mapping (tài khoản cũ chuyển đổi),
        // fallback sang role enum hiện tại
        if (permissions.isEmpty() && user.getRole() != null) {
            permissions.addAll(getDefaultPermissionsForLegacyRole(user.getRole()));
        }

        return permissions;
    }

    @Transactional(readOnly = true)
    public Set<String> getRoleCodesForUser(User user) {
        if (user == null) {
            return Collections.emptySet();
        }

        Set<String> roles = new HashSet<>();
        if (user.getSystemRoles() != null && !user.getSystemRoles().isEmpty()) {
            for (SystemRole role : user.getSystemRoles()) {
                roles.add(role.getRoleCode());
            }
        }

        if (roles.isEmpty() && user.getRole() != null) {
            roles.add(user.getRole());
        }

        return roles;
    }

    private Set<String> getDefaultPermissionsForLegacyRole(String roleStr) {
        UserRole role = UserRole.fromValue(roleStr);
        Set<String> perms = new HashSet<>();
        switch (role) {
            case ADMIN:
                perms.addAll(List.of(
                        "user:read", "user:create", "user:update", "user:delete",
                        "attendance:checkin", "attendance:read_all", "attendance:manual_checkout", "attendance:approve_remote",
                        "leave:read_all", "leave:approve",
                        "shift:read", "shift:write", "schedule:read", "schedule:assign",
                        "org:read", "org:write",
                        "audit:read", "role:manage", "system:config"
                ));
                break;
            case EXECUTIVE:
                perms.addAll(List.of(
                        "user:read", "attendance:read_all", "leave:read_all", "schedule:read", "org:read",
                        "payroll:read_all", "payroll:approve", "payroll:lock", "payroll:export",
                        "audit:read"
                ));
                break;
            case MANAGER:
                perms.addAll(List.of(
                        "user:read", "attendance:checkin", "attendance:read_own", "attendance:read_dept",
                        "attendance:manual_checkout", "attendance:approve_remote",
                        "leave:submit", "leave:read_own", "leave:approve",
                        "correction:submit", "correction:approve",
                        "shift:read", "schedule:read", "schedule:assign", "org:read",
                        "payroll:read_own"
                ));
                break;
            case EMPLOYEE:
            default:
                perms.addAll(List.of(
                        "attendance:checkin", "attendance:read_own",
                        "leave:submit", "leave:read_own",
                        "correction:submit",
                        "shift:read", "schedule:read",
                        "payroll:read_own"
                ));
                break;
        }
        return perms;
    }

    @Transactional(readOnly = true)
    public List<PermissionDTO> getAllPermissions() {
        return permissionRepository.findAllByOrderByModuleAscCodeAsc()
                .stream().map(PermissionDTO::fromEntity).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<RoleDTO> getRolesByTenant(Long tenantId) {
        return systemRoleRepository.findByTenantIdWithPermissions(tenantId)
                .stream().map(RoleDTO::fromEntity).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public RoleDTO getRoleById(Long tenantId, Long roleId) {
        SystemRole role = systemRoleRepository.findByIdWithPermissions(tenantId, roleId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy vai trò"));
        return RoleDTO.fromEntity(role);
    }

    @Transactional
    public RoleDTO createRole(Long tenantId, RoleRequestDTO request, User actor) {
        if (request.getRoleCode() == null || request.getRoleCode().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã vai trò không được để trống");
        }
        String formattedCode = request.getRoleCode().trim().toUpperCase();
        if (!formattedCode.startsWith("ROLE_")) {
            formattedCode = "ROLE_" + formattedCode;
        }

        if (systemRoleRepository.existsByTenantIdAndRoleCode(tenantId, formattedCode)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã vai trò đã tồn tại trong doanh nghiệp");
        }

        Set<Permission> permissions = new HashSet<>();
        if (request.getPermissionCodes() != null && !request.getPermissionCodes().isEmpty()) {
            permissions.addAll(permissionRepository.findByCodeIn(request.getPermissionCodes()));
        }

        SystemRole newRole = SystemRole.builder()
                .tenantId(tenantId)
                .roleCode(formattedCode)
                .roleName(request.getRoleName())
                .description(request.getDescription())
                .isSystemDefault(false)
                .permissions(permissions)
                .build();

        SystemRole saved = systemRoleRepository.save(newRole);

        auditLogService.record("CREATE_ROLE", "SystemRole", saved.getId(), actor, null, saved.getRoleCode());

        return RoleDTO.fromEntity(saved);
    }

    @Transactional
    public RoleDTO updateRole(Long tenantId, Long roleId, RoleRequestDTO request, User actor) {
        SystemRole role = systemRoleRepository.findByIdWithPermissions(tenantId, roleId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy vai trò"));

        String oldDesc = role.getRoleName() + " (" + role.getRoleCode() + ")";

        if (request.getRoleName() != null && !request.getRoleName().isBlank()) {
            role.setRoleName(request.getRoleName());
        }
        if (request.getDescription() != null) {
            role.setDescription(request.getDescription());
        }

        if (request.getPermissionCodes() != null) {
            Set<Permission> perms = new HashSet<>(permissionRepository.findByCodeIn(request.getPermissionCodes()));
            role.setPermissions(perms);
        }

        SystemRole updated = systemRoleRepository.save(role);

        auditLogService.record("UPDATE_ROLE", "SystemRole", updated.getId(), actor, oldDesc, updated.getRoleName());

        return RoleDTO.fromEntity(updated);
    }

    @Transactional
    public void deleteRole(Long tenantId, Long roleId, User actor) {
        SystemRole role = systemRoleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy vai trò"));

        if (Boolean.TRUE.equals(role.getIsSystemDefault())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không thể xóa vai trò mặc định của hệ thống");
        }

        systemRoleRepository.delete(role);

        auditLogService.record("DELETE_ROLE", "SystemRole", roleId, actor, role.getRoleCode(), null);
    }

    @Transactional
    public void assignRolesToUser(Long tenantId, Long userId, Set<Long> roleIds, User actor) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        if (!Objects.equals(user.getTenantId(), tenantId)) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Người dùng không thuộc doanh nghiệp này");
        }

        List<SystemRole> roles = systemRoleRepository.findByTenantIdAndIdIn(tenantId, roleIds);
        user.setSystemRoles(new HashSet<>(roles));

        // Tự động đồng bộ trường role cũ sang role đầu tiên để tương thích ngược 100%
        if (!roles.isEmpty()) {
            user.setRole(roles.get(0).getRoleCode());
        }

        userRepository.save(user);

        auditLogService.record("ASSIGN_USER_ROLES", "User", userId, actor, null,
                roles.stream().map(SystemRole::getRoleCode).collect(Collectors.joining(", ")));
    }

    @Transactional(readOnly = true)
    public Set<String> getJobTitlePermissions(Long jobTitleId) {
        JobTitle jt = jobTitleRepository.findByIdWithPermissions(jobTitleId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chức danh"));
        if (jt.getPermissions() == null) {
            return Collections.emptySet();
        }
        return jt.getPermissions().stream().map(Permission::getCode).collect(Collectors.toSet());
    }

    @Transactional
    public Set<String> updateJobTitlePermissions(Long jobTitleId, Set<String> permissionCodes, User actor) {
        JobTitle jt = jobTitleRepository.findByIdWithPermissions(jobTitleId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chức danh"));

        Set<Permission> perms = new HashSet<>();
        if (permissionCodes != null && !permissionCodes.isEmpty()) {
            perms.addAll(permissionRepository.findByCodeIn(permissionCodes));
        }

        jt.setPermissions(perms);
        jobTitleRepository.save(jt);

        auditLogService.record("UPDATE_JOB_TITLE_PERMISSIONS", "JobTitle", jobTitleId, actor, null,
                permissionCodes != null ? String.join(", ", permissionCodes) : "");

        return perms.stream().map(Permission::getCode).collect(Collectors.toSet());
    }
}
