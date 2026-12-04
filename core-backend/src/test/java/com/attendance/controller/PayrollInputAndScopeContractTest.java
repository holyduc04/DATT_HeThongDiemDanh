package com.attendance.controller;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.payroll.service.CompensationAdministrationService;
import com.attendance.module.attendance.service.TimesheetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PayrollInputAndScopeContractTest {
    @Autowired MockMvc mvc;
    @MockBean CompensationAdministrationService compensation;
    @MockBean TimesheetService timesheets;
    @MockBean DataScopeService scope;
    @MockBean AuthenticatedUserService currentUser;
    @MockBean DepartmentRepository departments;

    private static final String ENROLLMENT = """
            {"userId":2,"effectiveFrom":"2026-12-01","contractKind":"LABOR_CONTRACT",
             "citizenship":"VIETNAMESE","contractStartDate":"2026-10-01","contractReference":"QA"}
            """;

    @Test @WithMockUser(authorities = "insurance:enrollment_manage")
    void invalidEnumsAndDatesAreValidationErrorsWithoutImplementationDetails() throws Exception {
        for (String body : List.of(ENROLLMENT.replace("LABOR_CONTRACT", "UNKNOWN"),
                ENROLLMENT.replace("VIETNAMESE", "UNKNOWN"),
                ENROLLMENT.replace("2026-12-01", "not-a-date"), "{", "")) {
            mvc.perform(post("/api/v1/compensation/employees/2/insurance-enrollments")
                            .contentType("application/json").content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VAL_001"))
                    .andExpect(jsonPath("$.message").value("Dữ liệu gửi lên không hợp lệ. Vui lòng kiểm tra các trường thông tin."));
        }
        verifyNoInteractions(compensation);
    }

    @Test @WithMockUser(authorities = "insurance:enrollment_manage")
    void validEnrollmentStillReachesServiceWithScopedActor() throws Exception {
        User actor = User.builder().id(1L).build();
        when(scope.canAccessUser(2L, "insurance:enrollment_manage")).thenReturn(true);
        when(currentUser.getCurrentUser()).thenReturn(actor);
        mvc.perform(post("/api/v1/compensation/employees/2/insurance-enrollments")
                .contentType("application/json").content(ENROLLMENT)).andExpect(status().isOk());
        verify(compensation).publishEnrollment(argThat(p -> p.userId().equals(2L)
                && p.contractKind() == CompensationAdministrationService.ContractKind.LABOR_CONTRACT), eq(actor));
    }

    @Test @WithMockUser(authorities = "timesheet:lock_company")
    void narrowLockGrantCannotLockTheWholeCompany() throws Exception {
        Department a = new Department(); a.setId(1L);
        Department b = new Department(); b.setId(2L);
        when(departments.findAll()).thenReturn(List.of(a, b));
        when(scope.canAccessDepartment(1L, "timesheet:lock_company")).thenReturn(true);
        mvc.perform(post("/api/v1/timesheets/periods/5/lock")).andExpect(status().isForbidden());
        verifyNoInteractions(timesheets);
    }
}
