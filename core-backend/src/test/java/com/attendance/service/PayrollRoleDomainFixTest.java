package com.attendance.service;

import com.attendance.module.auth.service.RoleDomainPermissionPolicy;
import com.attendance.module.auth.service.RoleDomainPermissionPolicy.Grant;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class PayrollRoleDomainFixTest {
    @Test void managersConfirmOnlyTheirDepartmentsAndOnlyHrLocksCompany() {
        for (String domain : Set.of("HR", "PAYROLL", "TECH", "BUSINESS")) {
            var grants = RoleDomainPermissionPolicy.payrollGrants("ROLE_MANAGER", domain, 1);
            assertTrue(grants.contains(new Grant("timesheet:confirm_dept", "SCOPE_DEPT_DIRECT")));
            assertEquals(domain.equals("HR"), grants.contains(new Grant("timesheet:lock_company", "SCOPE_TENANT")));
            assertEquals(domain.equals("HR"), grants.contains(new Grant("payroll:hr_confirm", "SCOPE_TENANT")));
            assertFalse(grants.stream().anyMatch(g -> Set.of("payroll:calculate", "payroll:approve", "disbursement:sign_approve").contains(g.permissionCode())));
        }
    }

    @Test void makerCheckerAndHrDutiesStaySeparate() {
        var maker = RoleDomainPermissionPolicy.managementGrants("ROLE_STAFF", "PAYROLL", 0);
        var checker = RoleDomainPermissionPolicy.managementGrants("ROLE_MANAGER", "PAYROLL", 1);
        assertTrue(maker.contains(new Grant("disbursement:create", "SCOPE_TENANT")));
        assertTrue(maker.contains(new Grant("payroll:export_unc", "SCOPE_TENANT")));
        assertFalse(maker.stream().anyMatch(g -> Set.of("payroll:reconcile_paid", "payroll:verify", "payroll:hr_confirm", "payroll:approve").contains(g.permissionCode())));
        assertTrue(checker.contains(new Grant("payroll:reconcile_paid", "SCOPE_TENANT")));
        assertFalse(checker.contains(new Grant("disbursement:create", "SCOPE_TENANT")));
        assertTrue(RoleDomainPermissionPolicy.payrollGrants("ROLE_STAFF", "HR", 0)
                .contains(new Grant("contract:salary_propose", "SCOPE_TENANT")));
        assertFalse(RoleDomainPermissionPolicy.payrollGrants("ROLE_STAFF", "HR", 0)
                .contains(new Grant("payroll:hr_confirm", "SCOPE_TENANT")));
    }

    @Test void directorsKeepBranchBoundaryAndNonBusinessAppointmentsGetNothing() {
        assertEquals(Set.of(new Grant("timesheet:confirm_dept", "SCOPE_ASSIGNED_BRANCH"),
                new Grant("timesheet:read_locked", "SCOPE_ASSIGNED_BRANCH")),
                RoleDomainPermissionPolicy.payrollGrants("ROLE_DIRECTOR", "BUSINESS", 1));
        assertTrue(RoleDomainPermissionPolicy.payrollGrants("ROLE_DIRECTOR", "GENERAL", 2)
                .contains(new Grant("salary-advance:policy_manage", "SCOPE_TENANT")));
        for (String role : Set.of("ROLE_INTERN", "ROLE_ADMIN"))
            for (String domain : Set.of("HR", "PAYROLL", "TECH", "BUSINESS", "GENERAL"))
                assertTrue(RoleDomainPermissionPolicy.payrollGrants(role, domain, 0).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.payrollGrants("ROLE_STAFF", "PAYROLL", 1).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.payrollGrants("ROLE_DIRECTOR", "BUSINESS", 2).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.payrollGrants("ROLE_DIRECTOR", "GENERAL", 1).isEmpty());
        assertTrue(RoleDomainPermissionPolicy.payrollGrants("ROLE_MANAGER", "HR", 0).isEmpty());
    }
}
