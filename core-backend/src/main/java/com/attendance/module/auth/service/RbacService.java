package com.attendance.module.auth.service;

import com.attendance.module.auth.model.AuthoritySource;
import com.attendance.module.auth.model.AuthorizationScope;
import com.attendance.module.auth.model.DomainPermission;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.PermissionGrant;
import com.attendance.module.auth.model.RolePermissionScopeType;
import com.attendance.module.auth.model.SystemRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.UserRoleLevel;
import com.attendance.module.auth.repository.AuthoritySourceRepository;
import com.attendance.module.auth.repository.AuthorizationScopeRepository;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.DomainPermissionRepository;
import com.attendance.module.auth.repository.JobTitleRepository;
import com.attendance.module.auth.repository.PermissionGrantRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.repository.RolePermissionScopeTypeRepository;
import com.attendance.module.auth.repository.SystemRoleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.repository.UserRoleLevelRepository;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.enums.AuthorizationScopeType;
import com.attendance.enums.AuthoritySourceStatus;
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
    private final JobTitleRepository jobTitleRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final PermissionGrantRepository permissionGrantRepository;
    private final AuthorizationScopeRepository authorizationScopeRepository;
    private final AuthoritySourceRepository authoritySourceRepository;
    private final RolePermissionScopeTypeRepository rolePermissionScopeTypeRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private final DomainPermissionRepository domainPermissionRepository;
    private final UserRoleLevelRepository userRoleLevelRepository;

    @Autowired
    public RbacService(
            PermissionRepository permissionRepository,
            SystemRoleRepository systemRoleRepository,
            JobTitleRepository jobTitleRepository,
            UserRepository userRepository,
            AuditLogService auditLogService,
            PermissionGrantRepository permissionGrantRepository,
            AuthorizationScopeRepository authorizationScopeRepository,
            AuthoritySourceRepository authoritySourceRepository,
            RolePermissionScopeTypeRepository rolePermissionScopeTypeRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            DomainPermissionRepository domainPermissionRepository,
            UserRoleLevelRepository userRoleLevelRepository) {
        this.permissionRepository = permissionRepository;
        this.systemRoleRepository = systemRoleRepository;
        this.jobTitleRepository = jobTitleRepository;
        this.userRepository = userRepository;
        this.auditLogService = auditLogService;
        this.permissionGrantRepository = permissionGrantRepository;
        this.authorizationScopeRepository = authorizationScopeRepository;
        this.authoritySourceRepository = authoritySourceRepository;
        this.rolePermissionScopeTypeRepository = rolePermissionScopeTypeRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
        this.domainPermissionRepository = domainPermissionRepository;
        this.userRoleLevelRepository = userRoleLevelRepository;
    }

    public RbacService(
            PermissionRepository permissionRepository,
            SystemRoleRepository systemRoleRepository,
            JobTitleRepository jobTitleRepository,
            UserRepository userRepository,
            AuditLogService auditLogService) {
        this(permissionRepository, systemRoleRepository, jobTitleRepository, userRepository, auditLogService,
                null, null, null, null, null, null, null, null);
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
        AuthorizationScope scope = grant.getScope();
        if (scope == null) {
            return false;
        }
        if (resource == null) {
            return true;
        }

        AuthorizationScopeType scopeType;
        try {
            scopeType = AuthorizationScopeType.fromValue(scope.getScopeType());
        } catch (IllegalArgumentException ignored) {
            return false;
        }

        return switch (scopeType) {
            case SELF -> resource.getOwnerUserId() != null && resource.getOwnerUserId().equals(userId);
            case TENANT -> true;
            case DEPT_DIRECT -> resource.getDepartmentId() != null
                    && resource.getDepartmentId().equals(scope.getDepartmentId());
            case ASSIGNED_BRANCH -> resource.getBranchId() != null
                    && resource.getBranchId().equals(scope.getBranchId());
            case UNIT_TREE -> isWithinUnitTree(1L, scope.getDepartmentId(), resource.getDepartmentId());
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
        List<SystemRole> roles = systemRoleRepository.findAllWithPermissions();
        Set<Long> roleIds = roles.stream().map(SystemRole::getId).collect(Collectors.toSet());
        Map<Long, String> permissionCodes = permissionRepository.findAll().stream()
                .collect(Collectors.toMap(Permission::getId, Permission::getCode));
        Map<Long, Map<String, String>> scopesByRole = rolePermissionScopeTypeRepository.findByRoleIdIn(roleIds).stream()
                .collect(Collectors.groupingBy(RolePermissionScopeType::getRoleId,
                        Collectors.toMap(mapping -> permissionCodes.getOrDefault(mapping.getPermissionId(), ""),
                                RolePermissionScopeType::getScopeType)));
        return roles.stream().map(role -> RoleDTO.fromEntity(role, scopesByRole.getOrDefault(role.getId(), Collections.emptyMap())))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public RoleDTO getRoleById(Long tenantId, Long roleId) {
        SystemRole role = systemRoleRepository.findByIdWithPermissions(roleId)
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
                .permissions(permissions)
                .build();

        SystemRole saved = systemRoleRepository.save(newRole);
        savePermissionScopes(saved, permissions, request.getPermissionScopeTypes());

        auditLogService.record("CREATE_ROLE", "SystemRole", saved.getId(), actor, null, saved.getRoleCode());

        return toRoleDTO(saved);
    }

    @Transactional
    public RoleDTO updateRole(Long tenantId, Long roleId, RoleRequestDTO request, User actor) {
        SystemRole role = systemRoleRepository.findByIdWithPermissions(roleId)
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
            if (perms.size() != request.getPermissionCodes().size()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Danh sách quyền có mã không hợp lệ");
            }
            role.setPermissions(perms);
            if (request.getPermissionScopeTypes() == null) {
                Map<String, String> existingScopes = rolePermissionScopeTypeRepository.findByRoleId(roleId).stream()
                        .collect(Collectors.toMap(mapping -> permissionRepository.findById(mapping.getPermissionId())
                                .map(Permission::getCode).orElse(""), RolePermissionScopeType::getScopeType));
                savePermissionScopes(role, perms, existingScopes);
            } else {
                savePermissionScopes(role, perms, request.getPermissionScopeTypes());
            }
        }

        SystemRole updated = systemRoleRepository.save(role);

        auditLogService.record("UPDATE_ROLE", "SystemRole", updated.getId(), actor, oldDesc, updated.getRoleName());

        return toRoleDTO(updated);
    }

    private RoleDTO toRoleDTO(SystemRole role) {
        Map<Long, String> permissionCodes = permissionRepository.findAll().stream()
                .collect(Collectors.toMap(Permission::getId, Permission::getCode));
        Map<String, String> scopes = rolePermissionScopeTypeRepository.findByRoleId(role.getId()).stream()
                .collect(Collectors.toMap(mapping -> permissionCodes.getOrDefault(mapping.getPermissionId(), ""),
                        RolePermissionScopeType::getScopeType));
        return RoleDTO.fromEntity(role, scopes);
    }

    private void savePermissionScopes(SystemRole role, Set<Permission> permissions, Map<String, String> requested) {
        Map<String, String> scopes = requested == null ? Collections.emptyMap() : requested;
        Set<String> selectedCodes = permissions.stream().map(Permission::getCode).collect(Collectors.toSet());
        if (!scopes.keySet().equals(selectedCodes)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Mỗi quyền được chọn phải có đúng một phạm vi dữ liệu");
        }
        rolePermissionScopeTypeRepository.deleteByRoleId(role.getId());
        for (Permission permission : permissions) {
            String scopeValue = scopes.get(permission.getCode());
            try {
                AuthorizationScopeType.fromValue(scopeValue);
            } catch (RuntimeException exception) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Phạm vi dữ liệu không hợp lệ");
            }
            rolePermissionScopeTypeRepository.save(RolePermissionScopeType.builder()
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
        if (roles.size() != 1 || !Set.of("ROLE_INTERN", "ROLE_STAFF", "ROLE_MANAGER", "ROLE_DIRECTOR", "ROLE_ADMIN")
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
            UserRoleLevel appointment = userRoleLevelRepository.findByUserIdAndRoleId(userId, selectedRole.getId())
                    .orElseGet(() -> new UserRoleLevel(userId, selectedRole.getId(), level));
            appointment.setLevel(level);
            userRoleLevelRepository.save(appointment);
        }
        roles.forEach(role -> provisionRoleAppointment(user, role));

        auditLogService.record("ASSIGN_USER_ROLES", "User", userId, actor, null,
                roles.stream().map(SystemRole::getRoleCode).collect(Collectors.joining(", ")));
    }

    private void revokeRoleAppointmentSources(User user) {
        requireProvisioningDependencies();
        List<AuthoritySource> sources = authoritySourceRepository.findBySubjectIdAndSourceType(
                user.getId(), "ROLE_APPOINTMENT");
        if (sources.isEmpty()) {
            return;
        }
        sources.forEach(source -> source.setStatus(AuthoritySourceStatus.REVOKED));
        authoritySourceRepository.saveAll(sources);

        List<Long> sourceIds = sources.stream().map(AuthoritySource::getId).toList();
        List<PermissionGrant> grants = permissionGrantRepository.findBySourceIdIn(sourceIds);
        grants.forEach(grant -> grant.setStatus(PermissionGrantStatus.REVOKED));
        permissionGrantRepository.saveAll(grants);
    }

    private void provisionRoleAppointment(User user, SystemRole role) {
        requireProvisioningDependencies();
        String reference = "ROLE_ASSIGNMENT:" + user.getId() + ":" + role.getId();
        AuthoritySource source = authoritySourceRepository
                .findFirstBySubjectIdAndSourceTypeAndRoleAssignmentRefAndStatus(
                        user.getId(), "ROLE_APPOINTMENT", reference, AuthoritySourceStatus.ACTIVE)
                .orElseGet(() -> AuthoritySource.builder()
                        .subjectId(user.getId())
                        .sourceType("ROLE_APPOINTMENT")
                        .roleAssignmentRef(reference)
                        .validFrom(LocalDateTime.now())
                        .build());
        source = authoritySourceRepository.save(source);

        Map<Long, Permission> permissions = role.getPermissions().stream()
                .collect(Collectors.toMap(Permission::getId, permission -> permission));
        List<RolePermissionScopeType> scopeMappings = rolePermissionScopeTypeRepository.findByRoleId(role.getId());
        if (!permissions.isEmpty() && scopeMappings.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Vai trò chưa được cấu hình phạm vi cho các quyền được gán");
        }

        Set<String> grantedKeys = new HashSet<>();
        for (RolePermissionScopeType mapping : scopeMappings) {
            Permission permission = permissions.get(mapping.getPermissionId());
            if (permission == null) {
                continue;
            }
            for (AuthorizationScope scope : resolveConcreteScopes(user, mapping.getScopeType())) {
                if (!grantedKeys.add(permission.getId() + ":" + scope.getId())) continue;
                permissionGrantRepository.save(PermissionGrant.builder()
                        .subjectId(user.getId())
                        .source(source)
                        .permission(permission)
                        .scope(scope)
                        .status(PermissionGrantStatus.ACTIVE)
                        .validFrom(LocalDateTime.now())
                        .build());
            }
        }
        if (domainPermissionRepository != null && userRoleLevelRepository != null
                && user.getDepartmentEntity() != null && user.getDepartmentEntity().getDomain() != null) {
            String domain = user.getDepartmentEntity().getDomain().trim().toUpperCase(Locale.ROOT);
            Map<String, Permission> domainCatalog = domainPermissionRepository.findByDomain(domain).stream()
                    .map(DomainPermission::getPermission).filter(Objects::nonNull)
                    .collect(Collectors.toMap(Permission::getCode, p -> p, (left, right) -> left));
            Set<String> titleCodes = user.getJobTitleEntity() == null ? Set.of()
                    : user.getJobTitleEntity().getPermissions().stream().map(Permission::getCode).collect(Collectors.toSet());
            int level = userRoleLevelRepository.findByUserIdAndRoleId(user.getId(), role.getId())
                    .map(UserRoleLevel::getLevel).orElse(0);
            for (RoleDomainPermissionPolicy.Grant selected : RoleDomainPermissionPolicy.managementGrants(
                    role.getRoleCode(), domain, level)) {
                Permission permission = permissionRepository.findByCode(selected.permissionCode())
                        .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                                "Thiếu quyền quản lý nghiệp vụ trong danh mục"));
                for (AuthorizationScope scope : resolveConcreteScopes(user, selected.scopeType())) {
                    if (!grantedKeys.add(permission.getId() + ":" + scope.getId())) continue;
                    permissionGrantRepository.save(PermissionGrant.builder()
                            .subjectId(user.getId()).source(source).permission(permission).scope(scope)
                            .status(PermissionGrantStatus.ACTIVE).validFrom(LocalDateTime.now()).build());
                }
            }
            for (RoleDomainPermissionPolicy.Grant selected : RoleDomainPermissionPolicy.select(
                    role.getRoleCode(), domain, level, domainCatalog.keySet(), titleCodes)) {
                Permission permission = domainCatalog.get(selected.permissionCode());
                for (AuthorizationScope scope : resolveConcreteScopes(user, selected.scopeType())) {
                    if (!grantedKeys.add(permission.getId() + ":" + scope.getId())) continue;
                    permissionGrantRepository.save(PermissionGrant.builder()
                            .subjectId(user.getId()).source(source).permission(permission).scope(scope)
                            .status(PermissionGrantStatus.ACTIVE).validFrom(LocalDateTime.now()).build());
                }
            }
        }
    }

    private List<AuthorizationScope> resolveConcreteScopes(User user, String persistedScopeType) {
        AuthorizationScopeType scopeType;
        try {
            scopeType = AuthorizationScopeType.fromValue(persistedScopeType);
        } catch (IllegalArgumentException exception) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Phạm vi quyền không hợp lệ");
        }

        return switch (scopeType) {
            case SELF -> findScope(1L, scopeType, "SELF").stream().toList();
            case TENANT -> findScope(1L, scopeType, "TENANT").stream().toList();
            case DEPT_DIRECT, UNIT_TREE -> departmentRepository.findByManagerId(user.getId())
                    .stream()
                    .map(department -> authorizationScopeRepository.findByScopeTypeAndTargetKey(scopeType.value(), scopeType == AuthorizationScopeType.UNIT_TREE
                                    ? "DEPARTMENT_TREE:" + department.getId()
                                    : "DEPARTMENT:" + department.getId()))
                    .flatMap(Optional::stream)
                    .toList();
            case ASSIGNED_BRANCH -> branchRepository.findByManagerId(user.getId())
                    .stream()
                    .map(branch -> authorizationScopeRepository.findByScopeTypeAndTargetKey(scopeType.value(), "BRANCH:" + branch.getId()))
                    .flatMap(Optional::stream)
                    .toList();
        };
    }

    private Optional<AuthorizationScope> findScope(Long tenantId, AuthorizationScopeType scopeType, String targetKey) {
        return authorizationScopeRepository.findByScopeTypeAndTargetKey(scopeType.value(), targetKey);
    }

    private void requireProvisioningDependencies() {
        if (permissionGrantRepository == null || authorizationScopeRepository == null
                || authoritySourceRepository == null || rolePermissionScopeTypeRepository == null
                || departmentRepository == null || branchRepository == null) {
            throw new IllegalStateException("Hạ tầng cấp permission chưa được cấu hình");
        }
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

        // Permission overlays are materialized grants; refresh every holder immediately.
        for (User holder : userRepository.findByJobTitleEntityId(jobTitleId)) {
            if (holder.getSystemRoles() == null || holder.getSystemRoles().isEmpty()) continue;
            revokeRoleAppointmentSources(holder);
            holder.getSystemRoles().forEach(role -> provisionRoleAppointment(holder, role));
        }

        auditLogService.record("UPDATE_JOB_TITLE_PERMISSIONS", "JobTitle", jobTitleId, actor, null,
                permissionCodes != null ? String.join(", ", permissionCodes) : "");

        return perms.stream().map(Permission::getCode).collect(Collectors.toSet());
    }
}
