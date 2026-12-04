package com.attendance.service;

import com.attendance.module.auth.service.RoleDomainPermissionPolicy;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RoleDomainPermissionPolicyTest {
    @Test
    void directorLevelTwoRequiresGeneralDomain() {
        Set<String> catalog = Set.of("report:executive", "payroll:approve");
        assertEquals(2, RoleDomainPermissionPolicy.select("ROLE_DIRECTOR", "GENERAL", 2, catalog, Set.of()).size());
        assertTrue(RoleDomainPermissionPolicy.select("ROLE_DIRECTOR", "GENERAL", 1, catalog, Set.of()).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.select("ROLE_DIRECTOR", "PAYROLL", 2, catalog, Set.of()).isEmpty());
    }

    @Test
    void staffDomainGrantsDoNotDependOnSpecialistTitle() {
        Set<String> catalog = Set.of("payroll:calculate", "payroll:verify", "payroll:export");
        var grants = RoleDomainPermissionPolicy.select("ROLE_STAFF", "PAYROLL", 0, catalog, Set.of());
        assertEquals(Set.of(new RoleDomainPermissionPolicy.Grant("payroll:calculate", "SCOPE_TENANT")), grants);
        var extended = RoleDomainPermissionPolicy.select("ROLE_STAFF", "PAYROLL", 0, catalog,
                Set.of("payroll:export", "payroll:verify"));
        assertEquals(Set.of(
                new RoleDomainPermissionPolicy.Grant("payroll:calculate", "SCOPE_TENANT"),
                new RoleDomainPermissionPolicy.Grant("payroll:export", "SCOPE_TENANT")), extended);
        assertTrue(RoleDomainPermissionPolicy.select("ROLE_STAFF", "HR", 0, catalog,
                Set.of("payroll:calculate")).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.select("ROLE_INTERN", "PAYROLL", 0, catalog,
                Set.of("payroll:calculate")).isEmpty());
    }

    @Test
    void managerAndAdminRemainBounded() {
        Set<String> catalog = Set.of("payroll:verify", "payroll:calculate", "insurance:enrollment_manage");
        var manager = RoleDomainPermissionPolicy.select("ROLE_MANAGER", "PAYROLL", 1, catalog, Set.of());
        assertTrue(manager.contains(new RoleDomainPermissionPolicy.Grant("payroll:verify", "SCOPE_TENANT")));
        assertFalse(manager.stream().anyMatch(grant -> "payroll:calculate".equals(grant.permissionCode())));
        assertTrue(RoleDomainPermissionPolicy.select("ROLE_ADMIN", "PAYROLL", 0, catalog, Set.of()).isEmpty());
    }
}
