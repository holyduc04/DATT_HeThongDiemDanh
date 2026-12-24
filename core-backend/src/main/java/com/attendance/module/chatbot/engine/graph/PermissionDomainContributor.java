package com.attendance.module.chatbot.engine.graph;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.chatbot.engine.tool.DomainContextContributor;
import com.attendance.module.chatbot.engine.tool.DomainContextRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Lớp Cạnh Quyền Động (Zanzibar / ReBAC Overlay) trên Đồ thị Nghiệp vụ:
 * đọc trực tiếp {@code permission_grants} hiệu lực của CHÍNH {@code currentUser}
 * quanh nút {@code USER} (bản thân) và {@code DEPARTMENT} (phòng ban đang xét).
 */
@Component
@RequiredArgsConstructor
public class PermissionDomainContributor implements DomainContextContributor {

    public static final String DOMAIN = "PERMISSION";

    private static final Map<String, List<String>> DOMAIN_PERMISSION_PREFIXES = Map.of(
            "SCHEDULE", List.of("shift:", "schedule:", "leave:approve_ot"),
            "LEAVE", List.of("leave:", "shift:change"),
            "ATTENDANCE", List.of("attendance:", "timesheet:"),
            "PAYROLL", List.of("payroll:", "salary:", "contract:salary"),
            "POLICY", List.of("policy:", "announcement:", "system:")
    );

    private final ChatbotQuerySupport support;

    @Override
    public String domain() {
        return DOMAIN;
    }

    @Override
    public Set<String> requiredInputKeys() {
        return Set.of();
    }

    @Override
    public Set<String> enrichesDomains() {
        return Set.of("ORG", "SCHEDULE", "LEAVE", "ATTENDANCE", "PAYROLL");
    }

    @Override
    public int causalOrder() {
        return 10;
    }

    @Override
    public Optional<Map<String, Object>> contribute(DomainContextRequest request) {
        User currentUser = request.executionContext() != null ? request.executionContext().getCurrentUser() : null;
        if (currentUser == null || currentUser.getId() == null) {
            return Optional.empty();
        }
        Long deptId = request.getLong(DomainContextRequest.KEY_DEPARTMENT_ID);
        String keyword = request.getString(DomainContextRequest.KEY_QUERY);
        String focusDomain = request.getString(DomainContextRequest.KEY_FOCUS_DOMAIN);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("subjectUserId", currentUser.getId());
        out.put("subjectFullName", currentUser.getFullName());

        if (deptId != null) {
            List<Map<String, Object>> deptPerms = support.myPermissionsOnDepartment(currentUser, deptId);
            out.put("departmentId", deptId);
            out.put("departmentPermissionCount", deptPerms.size());
            out.put("departmentPermissions", deptPerms);
        }

        List<Map<String, Object>> relevant;
        if (keyword != null && !keyword.isBlank()) {
            relevant = support.myActivePermissions(currentUser, keyword);
        } else if (focusDomain != null && DOMAIN_PERMISSION_PREFIXES.containsKey(focusDomain.toUpperCase(Locale.ROOT))) {
            relevant = support.myActivePermissionsByPrefixes(
                    currentUser, DOMAIN_PERMISSION_PREFIXES.get(focusDomain.toUpperCase(Locale.ROOT)));
        } else {
            relevant = support.myActivePermissions(currentUser, null);
        }

        out.put("activePermissionCount", relevant.size());
        out.put("activePermissions", relevant);
        return relevant.isEmpty() && deptId == null ? Optional.empty() : Optional.of(out);
    }
}
