package com.attendance.service;

import com.attendance.module.auth.service.RoleDomainPermissionPolicy;
import com.attendance.module.auth.service.RoleDomainPermissionPolicy.Grant;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class RequestRoleDomainFixTest {
    @Test void managersApproveOnlyDirectDepartmentAndNeverAdvances() {
        for (String domain : Set.of("HR", "PAYROLL", "TECH", "BUSINESS")) {
            var grants = RoleDomainPermissionPolicy.requestGrants("ROLE_MANAGER", domain, 1);
            for (String code : Set.of("leave:approve", "leave:approve_ot", "correction:approve"))
                assertTrue(grants.contains(new Grant(code, "SCOPE_DEPT_DIRECT")));
            assertFalse(grants.stream().anyMatch(g -> g.permissionCode().equals("salary-advance:approve")));
            assertEquals(domain.equals("HR"), grants.contains(new Grant("timesheet:unlock", "SCOPE_TENANT")));
        }
    }

    @Test void directorsHaveBranchOrTenantApprovalAndOperationalStaffCannotApprove() {
        for (var appointment : java.util.Map.of("BUSINESS", 1, "GENERAL", 2).entrySet()) {
            String scope = appointment.getValue() == 1 ? "SCOPE_ASSIGNED_BRANCH" : "SCOPE_TENANT";
            var grants = RoleDomainPermissionPolicy.requestGrants("ROLE_DIRECTOR", appointment.getKey(), appointment.getValue());
            for (String code : Set.of("leave:approve", "leave:approve_ot", "correction:approve", "salary-advance:approve"))
                assertTrue(grants.contains(new Grant(code, scope)));
        }
        for (String domain : Set.of("HR", "PAYROLL"))
            assertEquals(Set.of(new Grant("salary-advance:read", "SCOPE_TENANT"),
                    new Grant("salary-advance:create_for_employee", "SCOPE_TENANT")),
                    RoleDomainPermissionPolicy.requestGrants("ROLE_STAFF", domain, 0));
    }

    @Test void technicalAdminInternsAndInvalidAppointmentsGainNothing() {
        for (String domain : Set.of("HR", "PAYROLL", "TECH", "BUSINESS", "GENERAL"))
            for (String role : Set.of("ROLE_ADMIN", "ROLE_INTERN"))
                assertTrue(RoleDomainPermissionPolicy.requestGrants(role, domain, 1).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.requestGrants("ROLE_MANAGER", "HR", 0).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.requestGrants("ROLE_DIRECTOR", "GENERAL", 1).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.requestGrants("ROLE_DIRECTOR", "BUSINESS", 2).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.requestGrants("ROLE_STAFF", "TECH", 1).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.requestGrants("ROLE_STAFF", "HR", 1).isEmpty());
    }
}
