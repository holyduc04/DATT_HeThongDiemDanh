package com.attendance.service;

import com.attendance.module.auth.service.RoleDomainPermissionPolicy;
import com.attendance.module.auth.service.RoleDomainPermissionPolicy.Grant;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class ScheduleRoleDomainFixTest {
    @Test void managementScopesAndDefinitionOwner() {
        for (String domain : Set.of("HR", "PAYROLL", "TECH", "BUSINESS")) {
            var grants = RoleDomainPermissionPolicy.scheduleGrants("ROLE_MANAGER", domain, 1);
            assertTrue(grants.contains(new Grant("shift:swap_approve", "SCOPE_DEPT_DIRECT")));
            assertTrue(grants.contains(new Grant("schedule:assign", domain.equals("HR") ? "SCOPE_TENANT" : "SCOPE_DEPT_DIRECT")));
            assertEquals(domain.equals("HR"), grants.contains(new Grant("shift:write", "SCOPE_TENANT")));
        }
        assertEquals(Set.of(new Grant("shift:swap_approve", "SCOPE_ASSIGNED_BRANCH"),
                new Grant("schedule:assign", "SCOPE_ASSIGNED_BRANCH")),
                RoleDomainPermissionPolicy.scheduleGrants("ROLE_DIRECTOR", "BUSINESS", 1));
        assertEquals(Set.of(new Grant("shift:swap_approve", "SCOPE_TENANT"), new Grant("schedule:assign", "SCOPE_TENANT")),
                RoleDomainPermissionPolicy.scheduleGrants("ROLE_DIRECTOR", "GENERAL", 2));
    }

    @Test void invalidAppointmentsAndNonManagersReceiveNoManagementGrants() {
        for (String domain : Set.of("HR", "PAYROLL", "TECH", "BUSINESS", "GENERAL"))
            for (String role : Set.of("ROLE_INTERN", "ROLE_STAFF", "ROLE_ADMIN"))
                assertTrue(RoleDomainPermissionPolicy.scheduleGrants(role, domain, 1).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.scheduleGrants("ROLE_MANAGER", "HR", 0).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.scheduleGrants("ROLE_DIRECTOR", "BUSINESS", 2).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.scheduleGrants("ROLE_DIRECTOR", "GENERAL", 1).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.scheduleGrants("ROLE_DIRECTOR", "HR", 2).isEmpty());
    }
}
