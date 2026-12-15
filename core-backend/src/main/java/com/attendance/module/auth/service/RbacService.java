package com.attendance.module.auth.service;

import com.attendance.module.auth.model.DomainPermission;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.PermissionGrant;
import com.attendance.module.auth.model.RolePermission;
import com.attendance.module.auth.model.SystemRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.UserRoleLevel;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.DomainPermissionRepository;
import com.attendance.module.auth.repository.PermissionGrantRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.repository.RolePermissionRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.repository.UserRoleLevelRepository;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.enums.AuthorizationScopeType;
import com.attendance.enums.PermissionGrantSourceType;
import com.attendance.enums.PermissionGrantStatus;
import com.attendance.module.auth.dto.PermissionDTO;
import com.attendance.module.auth.dto.RoleDTO;
import com.attendance.module.auth.dto.RoleRequestDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.security.ResourceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RbacService {

    private final PermissionRepository permissionRepository;
    private final SystemRoleRepository systemRoleRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final PermissionGrantRepository permissionGrantRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private final DomainPermissionRepository domainPermissionRepository;
    private final UserRoleLevelRepository userRoleLevelRepository;

    @org.springframework.context.annotation.Lazy
    @Autowired(required = false)
    private com.attendance.module.payroll.service.CompensationAdministrationService compensationAdministrationService;

    @org.springframework.context.annotation.Lazy
    @Autowired(required = false)
    private com.attendance.module.chatbot.service.ChatbotHandoffService chatbotHandoffService;

    @Autowired
    public RbacService(
            PermissionRepository permissionRepository,
            SystemRoleRepository systemRoleRepository,
            UserRepository userRepository,
            AuditLogService auditLogService,
            PermissionGrantRepository permissionGrantRepository,
            RolePermissionRepository rolePermissionRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            DomainPermissionRepository domainPermissionRepository,
            UserRoleLevelRepository userRoleLevelRepository) {
        this.permissionRepository = permissionRepository;
        this.systemRoleRepository = systemRoleRepository;
        this.userRepository = userRepository;
        this.auditLogService = auditLogService;
        this.permissionGrantRepository = permissionGrantRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
        this.domainPermissionRepository = domainPermissionRepository;
        this.userRoleLevelRepository = userRoleLevelRepository;
    }

    public RbacService(
            PermissionRepository permissionRepository,
            SystemRoleRepository systemRoleRepository,
            UserRepository userRepository,
            AuditLogService auditLogService) {
        this(permissionRepository, systemRoleRepository, userRepository, auditLogService,
                null, null, null, null, null, null);
    }

    @Transactional(readOnly = true)
    public Set<String> getPermissionsForUser(User user) {
        if (user == null) {
            return Collections.emptySet();
        }

        if (permissionGrantRepository == null || user.getId() == null) {
            return Collections.emptySet();
        }

        return permissionGrantRepository.findActiveGrantsForSubject(user.getId(), LocalDateTime.now())
                .stream()
                .map(PermissionGrant::getPermission)
                .filter(Objects::nonNull)
                .map(Permission::getCode)
                .collect(Collectors.toUnmodifiableSet());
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

        return roles;
    }

    @Transactional(readOnly = true)
    public boolean hasPermissionWithScope(Long userId, String permissionCode, ResourceContext resource) {
        if (userId == null || permissionCode == null || permissionGrantRepository == null) {
            return false;
        }

        return permissionGrantRepository.findActiveGrantsForSubjectAndPermission(
                        userId, permissionCode, LocalDateTime.now())
                .stream()
                .anyMatch(grant -> scopeAllows(grant, userId, resource));
    }

    private boolean scopeAllows(PermissionGrant grant, Long userId, ResourceContext resource) {
        if (grant == null || grant.getScopeType() == null) {
            return false;
        }
        if (resource == null) {
            return true;
        }

        AuthorizationScopeType scopeType;
        try {
            scopeType = AuthorizationScopeType.fromValue(grant.getScopeType());
        } catch (IllegalArgumentException ignored) {
            return false;
        }

        return switch (scopeType) {
            case SELF -> resource.getOwnerUserId() != null && resource.getOwnerUserId().equals(userId);
            case TENANT -> true;
            case DEPT_DIRECT -> resource.getDepartmentId() != null
                    && resource.getDepartmentId().equals(grant.getDepartmentId());
            case ASSIGNED_BRANCH -> resource.getBranchId() != null
                    && resource.getBranchId().equals(grant.getBranchId());
            case UNIT_TREE -> isWithinUnitTree(1L, grant.getDepartmentId(), resource.getDepartmentId());
        };
    }

    private boolean isWithinUnitTree(Long tenantId, Long rootDepartmentId, Long resourceDepartmentId) {
        if (tenantId == null || rootDepartmentId == null || resourceDepartmentId == null || departmentRepository == null) {
            return false;
        }
        return departmentRepository.findSubtreeIds(List.of(rootDepartmentId)).contains(resourceDepartmentId);
    }

    @Transactional(readOnly = true)
    public List<PermissionDTO> getAllPermissions() {
        return permissionRepository.findAllByOrderByModuleAscCodeAsc()
                .stream().map(PermissionDTO::fromEntity).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<RoleDTO> getRolesByTenant(Long tenantId) {
        List<SystemRole> roles = systemRoleRepository.findAll();
        Set<Long> roleIds = roles.stream().map(SystemRole::getId).collect(Collectors.toSet());
        Map<Long, String> permissionCodes = permissionRepository.findAll().stream()
                .collect(Collectors.toMap(Permission::getId, Permission::getCode));
        Map<Long, Map<String, String>> scopesByRole = rolePermissionRepository.findByRoleIdIn(roleIds).stream()
                .filter(mapping -> permissionCodes.containsKey(mapping.getPermissionId()))
                .collect(Collectors.groupingBy(RolePermission::getRoleId,
                        Collectors.toMap(mapping -> permissionCodes.get(mapping.getPermissionId()),
                                RolePermission::getScopeType)));
        return roles.stream().map(role -> RoleDTO.fromEntity(role, scopesByRole.getOrDefault(role.getId(), Collections.emptyMap())))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public RoleDTO getRoleById(Long tenantId, Long roleId) {
        SystemRole role = systemRoleRepository.findById(roleId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy vai trò"));
        return toRoleDTO(role);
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

        if (systemRoleRepository.existsByRoleCode(formattedCode)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã vai trò đã tồn tại trong doanh nghiệp");
        }

        Set<Permission> permissions = new HashSet<>();
        if (request.getPermissionCodes() != null && !request.getPermissionCodes().isEmpty()) {
            permissions.addAll(permissionRepository.findByCodeIn(request.getPermissionCodes()));
            if (permissions.size() != request.getPermissionCodes().size()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Danh sách quyền có mã không hợp lệ");
            }
        }

        SystemRole newRole = SystemRole.builder()
                .roleCode(formattedCode)
                .roleName(request.getRoleName())
                .description(request.getDescription())
                .isSystemDefault(false)
                .build();

        SystemRole saved = systemRoleRepository.saveAndFlush(newRole);
        savePermissionScopes(saved, permissions, request.getPermissionScopeTypes());

        auditLogService.record("CREATE_ROLE", "SystemRole", saved.getId(), actor, null, saved.getRoleCode());

        return toRoleDTO(saved);
    }

    @Transactional
    public RoleDTO updateRole(Long tenantId, Long roleId, RoleRequestDTO request, User actor) {
        SystemRole role = systemRoleRepository.findById(roleId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy vai trò"));

        String oldDesc = role.getRoleName() + " (" + role.getRoleCode() + ")";

        if (request.getRoleName() != null && !request.getRoleName().isBlank()) {
            role.setRoleName(request.getRoleName());
        }
        if (request.getDescription() != null) {
            role.setDescription(request.getDescription());
        }

        SystemRole updated = systemRoleRepository.saveAndFlush(role);

        if (request.getPermissionCodes() != null) {
            Set<Permission> perms = new HashSet<>(permissionRepository.findByCodeIn(request.getPermissionCodes()));
            if (perms.size() != request.getPermissionCodes().size()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Danh sách quyền có mã không hợp lệ");
            }
            if (request.getPermissionScopeTypes() == null) {
                Map<Long, String> permIdToCode = permissionRepository
                        .findAllById(rolePermissionRepository.findByRoleId(roleId).stream()
                                .map(RolePermission::getPermissionId).collect(Collectors.toSet()))
                        .stream()
                        .collect(Collectors.toMap(Permission::getId, Permission::getCode));
                Map<String, String> existingScopes = rolePermissionRepository.findByRoleId(roleId).stream()
                        .filter(mapping -> permIdToCode.containsKey(mapping.getPermissionId()))
                        .collect(Collectors.toMap(mapping -> permIdToCode.get(mapping.getPermissionId()),
                                RolePermission::getScopeType));
                savePermissionScopes(updated, perms, existingScopes);
            } else {
                savePermissionScopes(updated, perms, request.getPermissionScopeTypes());
            }
        }

        if (request.getPermissionCodes() != null && hasProvisioningDependencies()) {
            syncActiveGrantsForRole(updated);
        }

        auditLogService.record("UPDATE_ROLE", "SystemRole", updated.getId(), actor, oldDesc, updated.getRoleName());

        return toRoleDTO(updated);
    }

    private boolean hasProvisioningDependencies() {
        return permissionGrantRepository != null && rolePermissionRepository != null
                && departmentRepository != null && branchRepository != null;
    }

    private void syncActiveGrantsForRole(SystemRole role) {
        List<User> affectedUsers = userRepository.findBySystemRoleId(role.getId());
        if (affectedUsers == null || affectedUsers.isEmpty()) {
            return;
        }
        for (User user : affectedUsers) {
            String reference = "ROLE_ASSIGNMENT:" + user.getId() + ":" + role.getId();
            List<PermissionGrant> existingGrants = permissionGrantRepository
                    .findByUserIdAndSourceTypeAndSourceRefAndStatus(
                            user.getId(), PermissionGrantSourceType.ROLE, reference, PermissionGrantStatus.ACTIVE);
            if (!existingGrants.isEmpty()) {
                existingGrants.forEach(grant -> grant.setStatus(PermissionGrantStatus.REVOKED));
                permissionGrantRepository.saveAll(existingGrants);
                permissionGrantRepository.flush();
            }
            provisionRoleAppointment(user, role);
        }
    }

    private RoleDTO toRoleDTO(SystemRole role) {
        Map<Long, String> permissionCodes = permissionRepository.findAll().stream()
                .collect(Collectors.toMap(Permission::getId, Permission::getCode));
        Map<String, String> scopes = rolePermissionRepository.findByRoleId(role.getId()).stream()
                .filter(mapping -> permissionCodes.containsKey(mapping.getPermissionId()))
                .collect(Collectors.toMap(mapping -> permissionCodes.get(mapping.getPermissionId()),
                        RolePermission::getScopeType));
        return RoleDTO.fromEntity(role, scopes);
    }

    private void savePermissionScopes(SystemRole role, Set<Permission> permissions, Map<String, String> requested) {
        Map<String, String> scopes = requested == null ? Collections.emptyMap() : requested;
        Set<String> selectedCodes = permissions.stream().map(Permission::getCode).collect(Collectors.toSet());
        if (!scopes.keySet().equals(selectedCodes)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Mỗi quyền được chọn phải có đúng một phạm vi dữ liệu");
        }
        rolePermissionRepository.deleteByRoleId(role.getId());
        rolePermissionRepository.flush();
        for (Permission permission : permissions) {
            String scopeValue = scopes.get(permission.getCode());
            try {
                AuthorizationScopeType.fromValue(scopeValue);
            } catch (RuntimeException exception) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Phạm vi dữ liệu không hợp lệ");
            }
            rolePermissionRepository.save(RolePermission.builder()
                    .roleId(role.getId()).permissionId(permission.getId()).scopeType(scopeValue).build());
        }
    }

    @Transactional
    public void deleteRole(Long tenantId, Long roleId, User actor) {
        SystemRole role = systemRoleRepository.findById(roleId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy vai trò"));

        if (Boolean.TRUE.equals(role.getIsSystemDefault())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không thể xóa vai trò mặc định của hệ thống");
        }

        if (rolePermissionRepository != null) {
            rolePermissionRepository.deleteByRoleId(roleId);
        }
        systemRoleRepository.delete(role);

        auditLogService.record("DELETE_ROLE", "SystemRole", roleId, actor, role.getRoleCode(), null);
    }

    @Transactional
    public void assignRolesToUser(Long tenantId, Long userId, Set<Long> roleIds, User actor) {
        assignRolesToUser(tenantId, userId, roleIds, null, actor);
    }

    @Transactional
    public void assignRolesToUser(Long tenantId, Long userId, Set<Long> roleIds, Integer requestedLevel, User actor) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        if (!Objects.equals(1L, tenantId)) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Người dùng không thuộc doanh nghiệp này");
        }

        if (roleIds == null || roleIds.size() != 1) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mỗi tài khoản phải có đúng một vai trò hệ thống");
        }
        List<SystemRole> roles = systemRoleRepository.findByIdIn(roleIds);
        if (roles.size() != 1 || !Set.of("ROLE_INTERN", "ROLE_EMPLOYEE", "ROLE_STAFF", "ROLE_MANAGER", "ROLE_DIRECTOR", "ROLE_ADMIN")
                .contains(roles.getFirst().getRoleCode())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Vai trò hệ thống không thuộc bộ vai trò đang sử dụng");
        }
        SystemRole selectedRole = roles.getFirst();
        String domain = user.getDepartmentEntity() == null ? null : user.getDepartmentEntity().getDomain();
        if (domain == null || domain.isBlank()
                || ("ROLE_ADMIN".equals(selectedRole.getRoleCode()) && !"TECH".equalsIgnoreCase(domain))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Vai trò cần thuộc domain phù hợp");
        }
        int existingLevel = userRoleLevelRepository == null ? 0
                : userRoleLevelRepository.findByUserIdAndRoleId(userId, selectedRole.getId())
                    .map(UserRoleLevel::getLevel).orElse(-1);
        int level = requestedLevel != null ? requestedLevel
                : existingLevel >= 0 ? existingLevel
                : Set.of("ROLE_DIRECTOR", "ROLE_MANAGER").contains(selectedRole.getRoleCode()) ? 1 : 0;
        boolean validLevel = switch (selectedRole.getRoleCode()) {
            case "ROLE_DIRECTOR" -> (level == 1 && "BUSINESS".equalsIgnoreCase(domain))
                    || (level == 2 && "GENERAL".equalsIgnoreCase(domain));
            case "ROLE_MANAGER" -> level == 1 && !"GENERAL".equalsIgnoreCase(domain);
            default -> level == 0;
        };
        if (!validLevel) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cấp bậc không hợp lệ với vai trò và domain");
        }
        revokeRoleAppointmentSources(user);
        user.setSystemRoles(new HashSet<>(roles));
        user.setRole(selectedRole.getRoleCode());
        userRepository.saveAndFlush(user);
        if (userRoleLevelRepository != null) {
            userRoleLevelRepository.updateLevel(userId, selectedRole.getId(), level);
        }
        roles.forEach(role -> provisionRoleAppointment(user, role));
        if (compensationAdministrationService != null
                && user.getJobTitleEntity() != null && user.getJobTitleEntity().getId() != null
                && user.getBranch() != null && user.getBranch().getId() != null
                && user.getDepartmentEntity() != null && user.getDepartmentEntity().getDomain() != null
                && compensationAdministrationService.hasAssignment(userId)) {
            compensationAdministrationService.recordAssignment(user, actor, java.time.LocalDate.now());
        }

        auditLogService.record("ASSIGN_USER_ROLES", "User", userId, actor, null,
                roles.stream().map(SystemRole::getRoleCode).collect(Collectors.joining(", ")));
        if (chatbotHandoffService != null) {
            try {
                chatbotHandoffService.autoResolveMatchingHandoffs(userId, Set.of("role"), actor);
            } catch (Exception ignored) {
                // Không làm ảnh hưởng giao dịch phân vai trò chính
            }
        }
    }

    private void revokeRoleAppointmentSources(User user) {
        requireProvisioningDependencies();
        List<PermissionGrant> grants = permissionGrantRepository.findByUserIdAndSourceTypeAndStatus(
                user.getId(), PermissionGrantSourceType.ROLE, PermissionGrantStatus.ACTIVE);
        if (grants.isEmpty()) {
            return;
        }
        grants.forEach(grant -> grant.setStatus(PermissionGrantStatus.REVOKED));
        permissionGrantRepository.saveAll(grants);
        permissionGrantRepository.flush();
    }

    private void provisionRoleAppointment(User user, SystemRole role) {
        requireProvisioningDependencies();
        String reference = "ROLE_ASSIGNMENT:" + user.getId() + ":" + role.getId();

        List<RolePermission> scopeMappings = rolePermissionRepository.findByRoleId(role.getId());
        if (scopeMappings.isEmpty()) {
            return;
        }
        Map<Long, Permission> permissions = permissionRepository
                .findAllById(scopeMappings.stream().map(RolePermission::getPermissionId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(Permission::getId, permission -> permission));

        LocalDateTime now = LocalDateTime.now();
        for (RolePermission mapping : scopeMappings) {
            Permission permission = permissions.get(mapping.getPermissionId());
            if (permission == null) {
                continue;
            }
            for (ConcreteScope scope : resolveConcreteScopes(user, mapping.getScopeType())) {
                saveActiveGrant(user, permission, reference, scope, now);
            }
        }
        if (domainPermissionRepository != null && userRoleLevelRepository != null
                && user.getDepartmentEntity() != null && user.getDepartmentEntity().getDomain() != null) {
            String domain = user.getDepartmentEntity().getDomain().trim().toUpperCase(Locale.ROOT);
            Map<String, Permission> domainCatalog = domainPermissionRepository.findByDomain(domain).stream()
                    .map(DomainPermission::getPermission).filter(Objects::nonNull)
                    .collect(Collectors.toMap(Permission::getCode, p -> p, (left, right) -> left));
            // V94 retired job_title_permissions; export extensions follow (role, domain) policy directly.
            Set<String> domainExportExtensions = Set.of("attendance:export", "payroll:export");
            int level = userRoleLevelRepository.findByUserIdAndRoleId(user.getId(), role.getId())
                    .map(UserRoleLevel::getLevel).orElse(0);
            for (RoleDomainPermissionPolicy.Grant selected : RoleDomainPermissionPolicy.managementGrants(
                    role.getRoleCode(), domain, level)) {
                Permission permission = permissionRepository.findByCode(selected.permissionCode())
                        .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                                "Thiếu quyền quản lý nghiệp vụ trong danh mục"));
                for (ConcreteScope scope : resolveConcreteScopes(user, selected.scopeType())) {
                    saveActiveGrant(user, permission, reference, scope, now);
                }
            }
            for (RoleDomainPermissionPolicy.Grant selected : RoleDomainPermissionPolicy.select(
                    role.getRoleCode(), domain, level, domainCatalog.keySet(), domainExportExtensions)) {
                Permission permission = domainCatalog.get(selected.permissionCode());
                if (permission == null) {
                    continue;
                }
                for (ConcreteScope scope : resolveConcreteScopes(user, selected.scopeType())) {
                    saveActiveGrant(user, permission, reference, scope, now);
                }
            }
        }
    }

    private void saveActiveGrant(
            User user,
            Permission permission,
            String reference,
            ConcreteScope scope,
            LocalDateTime now) {
        PermissionGrant grant = permissionGrantRepository
                .findByUserIdAndPermissionIdAndSourceTypeAndScopeKey(
                        user.getId(), permission.getId(), PermissionGrantSourceType.ROLE, scope.scopeKey())
                .orElseGet(PermissionGrant::new);
        grant.setUserId(user.getId());
        grant.setPermission(permission);
        grant.setSourceType(PermissionGrantSourceType.ROLE);
        grant.setSourceRef(reference);
        grant.setScopeType(scope.scopeType());
        grant.setScopeKey(scope.scopeKey());
        grant.setBranchId(scope.branchId());
        grant.setDepartmentId(scope.departmentId());
        grant.setStatus(PermissionGrantStatus.ACTIVE);
        grant.setValidFrom(now);
        grant.setValidTo(null);
        permissionGrantRepository.save(grant);
    }

    private record ConcreteScope(String scopeType, String scopeKey, Long branchId, Long departmentId) {}

    private List<ConcreteScope> resolveConcreteScopes(User user, String persistedScopeType) {
        AuthorizationScopeType scopeType;
        try {
            scopeType = AuthorizationScopeType.fromValue(persistedScopeType);
        } catch (IllegalArgumentException exception) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phạm vi quyền không hợp lệ");
        }

        return switch (scopeType) {
            case SELF -> List.of(new ConcreteScope(scopeType.value(), "SELF", null, null));
            case TENANT -> List.of(new ConcreteScope(scopeType.value(), "TENANT", null, null));
            case DEPT_DIRECT, UNIT_TREE -> departmentRepository.findByManagerId(user.getId())
                    .stream()
                    .map(department -> new ConcreteScope(
                            scopeType.value(),
                            (scopeType == AuthorizationScopeType.UNIT_TREE ? "DEPARTMENT_TREE:" : "DEPARTMENT:")
                                    + department.getId(),
                            null,
                            department.getId()))
                    .toList();
            case ASSIGNED_BRANCH -> branchRepository.findByManagerId(user.getId())
                    .stream()
                    .map(branch -> new ConcreteScope(
                            scopeType.value(),
                            "BRANCH:" + branch.getId(),
                            branch.getId(),
                            null))
                    .toList();
        };
    }

    private void requireProvisioningDependencies() {
        if (permissionGrantRepository == null || rolePermissionRepository == null
                || departmentRepository == null || branchRepository == null) {
            throw new IllegalStateException("Hạ tầng cấp permission chưa được cấu hình");
        }
    }
}
