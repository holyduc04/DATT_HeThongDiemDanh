package com.attendance.module.chatbot.engine.kg;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.security.ResourceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Cổng MDO-RBAC duy nhất cho toàn bộ Knowledge Graph (dùng chung cho cả Chatbot lẫn Dashboard Overview).
 * Tập trung toàn bộ bảng quyền đọc tương đương và kiểm phạm vi vào 1 nơi duy nhất để tránh lệch quyền.
 */
@Component
public class GraphSecurityGate {

    private static final List<String> ATTENDANCE_READ_EQUIVALENTS = List.of(
            "attendance:read", "attendance:read_all", "attendance:read_scope", "attendance:read_dept"
    );
    private static final List<String> LEAVE_READ_EQUIVALENTS = List.of(
            "leave:read", "leave:read_all", "leave:read_scope", "leave:approve", "leave:approve_ot"
    );
    private static final List<String> SCHEDULE_READ_EQUIVALENTS = List.of(
            "schedule:read", "schedule:assign"
    );
    private static final List<String> PAYROLL_READ_EQUIVALENTS = List.of(
            "payroll:read", "payroll:read_all", "payroll:read_dept", "payroll:calculate",
            "payroll:verify", "payroll:hr_confirm", "payroll:approve", "payroll:view_payslip"
    );
    private static final Set<String> OVERVIEW_PERMS = Set.of("report:executive", "report:department");

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired(required = false)
    private RbacService rbacService;

    public GraphSecurityGate() {
    }

    public GraphSecurityGate(DataScopeService dataScopeService, RbacService rbacService) {
        this.dataScopeService = dataScopeService;
        this.rbacService = rbacService;
    }

    public List<String> expandReadPermissions(String permission) {
        if (permission == null || permission.isBlank()) {
            return List.of();
        }
        String norm = permission.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "attendance:read" -> ATTENDANCE_READ_EQUIVALENTS;
            case "leave:read" -> LEAVE_READ_EQUIVALENTS;
            case "schedule:read" -> SCHEDULE_READ_EQUIVALENTS;
            case "payroll:read" -> PAYROLL_READ_EQUIVALENTS;
            default -> List.of(permission.trim());
        };
    }

    public boolean canAccessPrivateUser(Long targetUserId, User currentUser, String permission) {
        if (currentUser == null || targetUserId == null) return false;
        if (Objects.equals(targetUserId, currentUser.getId())) return true;
        if (dataScopeService == null || permission == null || permission.isBlank()) return false;
        for (String perm : expandReadPermissions(permission)) {
            if (dataScopeService.canAccessUser(targetUserId, perm)) {
                return true;
            }
        }
        return false;
    }

    public boolean canAccessPrivateUserAny(Long targetUserId, User currentUser, String... permissions) {
        if (currentUser == null || targetUserId == null) return false;
        if (Objects.equals(targetUserId, currentUser.getId())) return true;
        if (dataScopeService == null || permissions == null) return false;
        for (String permission : permissions) {
            if (permission == null || permission.isBlank()) continue;
            for (String perm : expandReadPermissions(permission)) {
                if (dataScopeService.canAccessUser(targetUserId, perm)) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean canAccessDepartment(Long departmentId, User currentUser, String permission) {
        if (currentUser == null || departmentId == null) return false;
        if (dataScopeService == null || permission == null || permission.isBlank()) return false;
        for (String perm : expandReadPermissions(permission)) {
            if (dataScopeService.canAccessDepartment(departmentId, perm)) {
                return true;
            }
        }
        return false;
    }

    public boolean canAccessBranch(Long branchId, User currentUser, String permission) {
        if (currentUser == null || branchId == null) return false;
        if (dataScopeService == null || permission == null || permission.isBlank()) return false;
        ResourceContext rc = ResourceContext.builder()
                .resourceKind("BRANCH")
                .resourceId(branchId)
                .branchId(branchId)
                .build();
        for (String perm : expandReadPermissions(permission)) {
            if (dataScopeService.authorize(perm, rc)) {
                return true;
            }
        }
        return false;
    }

    public boolean canAccessCompany(User currentUser, String permission) {
        if (currentUser == null) return false;
        if (dataScopeService == null || permission == null || permission.isBlank()) return false;
        ResourceContext rc = ResourceContext.builder()
                .resourceKind("COMPANY")
                .build();
        for (String perm : expandReadPermissions(permission)) {
            if (dataScopeService.authorize(perm, rc)) {
                return true;
            }
        }
        return false;
    }

    public boolean canAccessOverview(User currentUser) {
        if (currentUser == null || currentUser.getId() == null) return false;
        Set<String> perms = resolvePermissions(currentUser);
        for (String p : OVERVIEW_PERMS) {
            if (perms.contains(p)) return true;
        }
        return false;
    }

    public Set<String> resolvePermissions(User user) {
        if (user == null || rbacService == null) return Set.of();
        try {
            Set<String> perms = rbacService.getPermissionsForUser(user);
            return perms != null ? perms : Set.of();
        } catch (Exception e) {
            return Set.of();
        }
    }

    public Set<Long> resolveVisibleUserIdsForOverview() {
        if (dataScopeService == null) return Set.of();
        Set<Long> visible = new LinkedHashSet<>();
        for (String perm : List.of("report:executive", "report:department",
                "attendance:read_all", "attendance:read_scope", "attendance:read_dept", "attendance:read")) {
            Set<Long> ids = dataScopeService.visibleUserIds(perm);
            if (ids != null) {
                visible.addAll(ids);
            }
        }
        return visible;
    }
}
