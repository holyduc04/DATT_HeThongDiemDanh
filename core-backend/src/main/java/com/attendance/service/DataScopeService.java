package com.attendance.service;

import com.attendance.model.User;
import com.attendance.repository.BranchRepository;
import com.attendance.repository.DepartmentRepository;
import com.attendance.repository.UserRepository;
import com.attendance.security.ActorContext;
import com.attendance.security.ResourceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Resolves row-level visibility from the authenticated user. Controllers must
 * use this service instead of trusting userId/department query parameters.
 */
@Service
public class DataScopeService {
    private final AuthenticatedUserService authenticatedUserService;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private final RbacService rbacService;

    @Autowired
    public DataScopeService(
            AuthenticatedUserService authenticatedUserService,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            RbacService rbacService) {
        this.authenticatedUserService = authenticatedUserService;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
        this.rbacService = rbacService;
    }

    public DataScopeService(
            AuthenticatedUserService authenticatedUserService,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository) {
        this(authenticatedUserService, userRepository, departmentRepository, branchRepository, null);
    }

    @Transactional(readOnly = true)
    public Set<Long> visibleUserIds() {
        return visibleUserIds("user:read");
    }

    /**
     * Resolves visible employees by evaluating the requested permission on
     * each resource. Scope is taken exclusively from persisted grants.
     */
    @Transactional(readOnly = true)
    public Set<Long> visibleUserIds(String permissionCode) {
        User current = authenticatedUserService.getCurrentUser();
        Long tenantId = current.getTenantId();
        if (tenantId == null) {
            throw new AccessDeniedException("Tài khoản chưa thuộc doanh nghiệp vận hành");
        }

        return userRepository.findByTenantId(tenantId).stream()
                .filter(target -> rbacService != null && rbacService.hasPermissionWithScope(
                        current.getId(), permissionCode, createResourceContext(target)))
                .map(User::getId)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
    }

    public boolean canAccessUser(Long targetUserId) {
        return canAccessUser(targetUserId, "user:read");
    }

    public boolean canAccessUser(Long targetUserId, String permissionCode) {
        if (targetUserId == null) return false;
        User current = authenticatedUserService.getCurrentUser();
        if (current.getTenantId() == null || rbacService == null) return false;
        return userRepository.findById(targetUserId)
                .filter(target -> current.getTenantId().equals(target.getTenantId()))
                .map(target -> rbacService.hasPermissionWithScope(
                        current.getId(), permissionCode, createResourceContext(target)))
                .orElse(false);
    }

    public Long currentTenantId() {
        User current = authenticatedUserService.getCurrentUser();
        Long tenantId = current.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("Tài khoản chưa được gắn tenant");
        }
        return tenantId;
    }

    public ActorContext getActorContext() {
        User current = authenticatedUserService.getCurrentUser();
        return ActorContext.builder()
                .accountId(current.getId())
                .tenantId(current.getTenantId())
                .roleCode(current.getRole())
                .departmentId(current.getDepartmentEntity() != null ? current.getDepartmentEntity().getId() : null)
                .branchId(current.getBranch() != null ? current.getBranch().getId() : null)
                .isPlatform(false)
                .build();
    }

    public ResourceContext createResourceContext(Long targetUserId) {
        if (targetUserId == null) return null;
        return userRepository.findById(targetUserId)
                .map(this::createResourceContext)
                .orElse(null);
    }

    public ResourceContext createResourceContext(User targetUser) {
        if (targetUser == null) return null;
        return ResourceContext.builder()
                .tenantId(targetUser.getTenantId())
                .resourceKind("USER")
                .resourceId(targetUser.getId())
                .ownerUserId(targetUser.getId())
                .departmentId(targetUser.getDepartmentEntity() != null ? targetUser.getDepartmentEntity().getId() : null)
                .branchId(targetUser.getBranch() != null ? targetUser.getBranch().getId() : null)
                .build();
    }

    public boolean authorize(String permissionCode, ResourceContext resource) {
        if (rbacService == null) return true;
        User current = authenticatedUserService.getCurrentUser();
        return rbacService.hasPermissionWithScope(current.getId(), permissionCode, resource);
    }
}
