package com.attendance.module.auth.service;

import java.util.*;

/** Bounds domain grants by system role, appointment level and job-title extension. */
public final class RoleDomainPermissionPolicy {
    public record Grant(String permissionCode, String scopeType) {}

    private RoleDomainPermissionPolicy() {}

    public static Set<Grant> managementGrants(String role, String domain, int level) {
        Set<Grant> grants = new LinkedHashSet<>(attendanceGrants(role, domain, level));
        grants.addAll(scheduleGrants(role, domain, level));
        grants.addAll(requestGrants(role, domain, level));
        grants.addAll(payrollGrants(role, domain, level));
        if (("ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role)) && level == 1 && "HR".equals(domain)) {
            grants.add(new Grant("user:update", "SCOPE_TENANT"));
            grants.add(new Grant("user:delete", "SCOPE_TENANT"));
            grants.add(new Grant("policy:manage", "SCOPE_TENANT"));
        }
        if ("ROLE_DIRECTOR".equals(role) && level == 2 && "GENERAL".equals(domain)) {
            grants.add(new Grant("bank:config", "SCOPE_TENANT"));
            grants.add(new Grant("policy:manage", "SCOPE_TENANT"));
        }
        return Collections.unmodifiableSet(grants);
    }

    /** Operational appointments restore the payroll chain without changing the permission catalog. */
    public static Set<Grant> payrollGrants(String role, String domain, int level) {
        if (domain == null) return Set.of();
        boolean manager = ("ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role)) && level == 1
                && Set.of("HR", "PAYROLL", "TECH", "BUSINESS").contains(domain);
        boolean staff = ("ROLE_STAFF".equals(role) || "ROLE_EMPLOYEE".equals(role)) && level == 0;
        boolean ceo = "ROLE_DIRECTOR".equals(role) && level == 2 && "GENERAL".equals(domain);
        boolean branchDirector = "ROLE_DIRECTOR".equals(role) && level == 1 && "BUSINESS".equals(domain);
        Set<Grant> grants = new LinkedHashSet<>();
        String managementScope = manager ? "SCOPE_DEPT_DIRECT"
                : ceo ? "SCOPE_TENANT" : branchDirector ? "SCOPE_ASSIGNED_BRANCH" : null;
        if (managementScope != null) {
            grants.add(new Grant("timesheet:confirm_dept", managementScope));
            grants.add(new Grant("timesheet:read_locked", managementScope));
        }
        if ((manager || staff) && Set.of("HR", "PAYROLL").contains(domain)) {
            grants.add(new Grant("contract:salary_read", "SCOPE_TENANT"));
            grants.add(new Grant("timesheet:read_locked", "SCOPE_TENANT"));
        }
        if ((manager || staff) && "HR".equals(domain))
            grants.add(new Grant("contract:salary_propose", "SCOPE_TENANT"));
        if (manager && "HR".equals(domain)) {
            for (String code : Set.of("timesheet:reject_dept", "timesheet:lock_company", "payroll:hr_confirm"))
                grants.add(new Grant(code, "SCOPE_TENANT"));
        }
        if (staff && "PAYROLL".equals(domain)) {
            for (String code : Set.of("disbursement:create", "payroll:export_unc", "payroll:adjustment_create"))
                grants.add(new Grant(code, "SCOPE_TENANT"));
        }
        if (manager && "PAYROLL".equals(domain))
            grants.add(new Grant("payroll:reconcile_paid", "SCOPE_TENANT"));
        if (ceo) grants.add(new Grant("salary-advance:policy_manage", "SCOPE_TENANT"));
        return Collections.unmodifiableSet(grants);
    }

    public static Set<Grant> requestGrants(String role, String domain, int level) {
        if (domain == null) return Set.of();
        Set<Grant> grants = new LinkedHashSet<>();
        boolean manager = ("ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role)) && level == 1
                && Set.of("HR", "PAYROLL", "TECH", "BUSINESS").contains(domain);
        String approvalScope = manager ? "SCOPE_DEPT_DIRECT"
                : "ROLE_DIRECTOR".equals(role) && level == 2 && "GENERAL".equals(domain) ? "SCOPE_TENANT"
                : "ROLE_DIRECTOR".equals(role) && level == 1 && "BUSINESS".equals(domain) ? "SCOPE_ASSIGNED_BRANCH" : null;
        if (approvalScope != null) {
            grants.add(new Grant("leave:read_scope", manager && "HR".equals(domain) ? "SCOPE_TENANT" : approvalScope));
            for (String code : Set.of("leave:approve", "leave:approve_ot", "correction:approve"))
                grants.add(new Grant(code, approvalScope));
            if (!manager) {
                grants.add(new Grant("salary-advance:read", approvalScope));
                grants.add(new Grant("salary-advance:approve", approvalScope));
            }
        }
        if (manager && "HR".equals(domain)) {
            grants.add(new Grant("leave:policy_manage", "SCOPE_TENANT"));
            grants.add(new Grant("timesheet:unlock", "SCOPE_TENANT"));
        }
        boolean staff = ("ROLE_STAFF".equals(role) || "ROLE_EMPLOYEE".equals(role)) && level == 0;
        if ((manager || staff) && Set.of("HR", "PAYROLL").contains(domain)) {
            grants.add(new Grant("salary-advance:read", "SCOPE_TENANT"));
            grants.add(new Grant("salary-advance:create_for_employee", "SCOPE_TENANT"));
        }
        return Collections.unmodifiableSet(grants);
    }

    public static Set<Grant> scheduleGrants(String role, String domain, int level) {
        if (domain == null) return Set.of();
        if (("ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role)) && level == 1
                && Set.of("HR", "PAYROLL", "TECH", "BUSINESS").contains(domain)) {
            Set<Grant> grants = new LinkedHashSet<>();
            grants.add(new Grant("shift:swap_approve", "SCOPE_DEPT_DIRECT"));
            grants.add(new Grant("schedule:assign", "HR".equals(domain) ? "SCOPE_TENANT" : "SCOPE_DEPT_DIRECT"));
            if ("HR".equals(domain)) grants.add(new Grant("shift:write", "SCOPE_TENANT"));
            return Collections.unmodifiableSet(grants);
        }
        if ("ROLE_DIRECTOR".equals(role)) {
            String scope = level == 2 && "GENERAL".equals(domain) ? "SCOPE_TENANT"
                    : level == 1 && "BUSINESS".equals(domain) ? "SCOPE_ASSIGNED_BRANCH" : null;
            if (scope != null) return Set.of(new Grant("shift:swap_approve", scope),
                    new Grant("schedule:assign", scope));
        }
        return Set.of();
    }

    /** Management duties use existing permission codes, independently of domain catalog extensions. */
    public static Set<Grant> attendanceGrants(String role, String domain, int level) {
        if (domain == null) return Set.of();
        if (("ROLE_MANAGER".equals(role) || "ROLE_LINE_MANAGER".equals(role)) && level == 1
                && Set.of("HR", "PAYROLL", "TECH", "BUSINESS").contains(domain)) {
            return Set.of(new Grant("attendance:read_scope", "HR".equals(domain) ? "SCOPE_TENANT" : "SCOPE_DEPT_DIRECT"),
                    new Grant("attendance:approve_remote", "SCOPE_DEPT_DIRECT"));
        }
        if ("ROLE_DIRECTOR".equals(role)) {
            String scope = level == 2 && "GENERAL".equals(domain) ? "SCOPE_TENANT"
                    : level == 1 && "BUSINESS".equals(domain) ? "SCOPE_ASSIGNED_BRANCH" : null;
            if (scope != null) return Set.of(new Grant("attendance:read_scope", scope),
                    new Grant("attendance:approve_remote", scope));
        }
        return Set.of();
    }

    public static Set<Grant> select(String roleCode, String domain, int level,
                                    Set<String> catalogPermissions, Set<String> titlePermissions) {
        if (roleCode == null || domain == null || catalogPermissions == null) return Set.of();
        String role = switch (roleCode) {
            case "ROLE_STAFF" -> "ROLE_EMPLOYEE";
            case "ROLE_LINE_MANAGER" -> "ROLE_MANAGER";
            default -> roleCode;
        };
        Set<String> core = new LinkedHashSet<>();
        Set<String> extension = new LinkedHashSet<>();
        String scope = "SCOPE_TENANT";
        switch (role) {
            case "ROLE_DIRECTOR" -> {
                if (level == 2 && "GENERAL".equals(domain)) core.addAll(catalogPermissions);
                else if (level == 1 && "BUSINESS".equals(domain)) {
                    core.addAll(Set.of("report:department", "report:export", "org:read"));
                    scope = "SCOPE_ASSIGNED_BRANCH";
                }
            }
            case "ROLE_MANAGER" -> {
                switch (domain) {
                    case "HR" -> core.addAll(Set.of("schedule:assign", "user:onboard", "face:manage", "attendance:export"));
                    case "PAYROLL" -> core.addAll(Set.of("payroll:verify", "insurance:enrollment_manage", "payroll:export"));
                    case "TECH" -> core.add("org:device_location_manage");
                    case "BUSINESS" -> {
                        core.addAll(Set.of("report:department", "report:export", "org:read"));
                        scope = "SCOPE_DEPT_DIRECT";
                    }
                    default -> { }
                }
            }
            case "ROLE_EMPLOYEE" -> {
                if ("HR".equals(domain)) {
                    core.addAll(Set.of("user:onboard", "face:manage"));
                    extension.add("attendance:export");
                }
                if ("PAYROLL".equals(domain)) {
                    core.add("payroll:calculate");
                    extension.add("payroll:export");
                }
            }
            default -> { } // Intern and technical admin receive no domain grants.
        }
        core.retainAll(catalogPermissions);
        extension.retainAll(catalogPermissions);
        extension.retainAll(titlePermissions == null ? Set.of() : titlePermissions);
        Set<Grant> result = new LinkedHashSet<>();
        for (String code : core) result.add(new Grant(code, scope));
        for (String code : extension) result.add(new Grant(code, scope));
        return Collections.unmodifiableSet(result);
    }
}
