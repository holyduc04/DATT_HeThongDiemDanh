package com.attendance.controller;

import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RequestAuthorizationContractTest {
    @Autowired MockMvc mvc;
    @MockBean DataScopeService scope;
    @MockBean EmployeeRequestRepository requests;
    @MockBean com.attendance.module.auth.repository.UserRepository users;

    @Test @WithMockUser(authorities = "salary-advance:create_for_employee")
    void advanceOperatorCanSelectOnlyScopedEmployeesWithoutPrivateFields() throws Exception {
        when(scope.visibleUserIds("salary-advance:create_for_employee")).thenReturn(Set.of(2L));
        when(users.findByIdIn(Set.of(2L))).thenReturn(List.of(User.builder().id(2L).fullName("QA")
                .email("private@example.test").build()));
        mvc.perform(get("/api/v1/compensation/employees").param("permission", "salary-advance:create_for_employee"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(2)).andExpect(jsonPath("$.data[0].email").doesNotExist());
        verify(users).findByIdIn(Set.of(2L));
        mvc.perform(get("/api/v1/compensation/employees").param("permission", "contract:salary_read"))
                .andExpect(status().isForbidden());
        verify(scope, never()).visibleUserIds("contract:salary_read");
    }

    @Test @WithMockUser(authorities = "salary-advance:submit_own")
    void personalSubmissionCannotSelectOtherEmployees() throws Exception {
        mvc.perform(get("/api/v1/compensation/employees").param("permission", "salary-advance:create_for_employee"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(users);
    }

    @Test @WithMockUser(authorities = "leave:policy_manage")
    void policyOnlyCannotReadOrApproveRequests() throws Exception {
        mvc.perform(get("/api/v1/leaves/all")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/leaves/1/status").contentType("application/json")
                .content("{\"status\":\"APPROVED\"}")).andExpect(status().isForbidden());
        verifyNoInteractions(requests);
    }

    @Test @WithMockUser(authorities = {"leave:approve_ot", "leave:policy_manage"})
    void overtimeScopeDoesNotExposeLeaveOrExpandThroughPolicy() throws Exception {
        when(scope.visibleUserIds(anyString())).thenAnswer(call -> switch ((String) call.getArgument(0)) {
            case "leave:approve_ot" -> Set.of(2L);
            case "leave:policy_manage" -> Set.of(2L, 3L);
            default -> Set.of();
        });
        var user = User.builder().id(2L).fullName("QA").build();
        var ot = EmployeeRequest.builder()
                .id(1L)
                .user(user)
                .requestType(EmployeeRequestType.OVERTIME)
                .payloadJson(EmployeeRequestPayload.toJson(
                        new EmployeeRequestPayload.LeavePayload("OT", "OVERTIME", false, false, false, null, null, null, null, List.of())))
                .build();
        var leave = EmployeeRequest.builder()
                .id(2L)
                .user(user)
                .requestType(EmployeeRequestType.LEAVE)
                .payloadJson(EmployeeRequestPayload.toJson(
                        new EmployeeRequestPayload.LeavePayload("LEAVE", "LEAVE", false, false, false, null, null, null, null, List.of())))
                .build();
        when(requests.findByRequestTypeInAndUserIdInOrderByCreatedAtDesc(
                List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME), Set.of(2L)))
                .thenReturn(List.of(ot, leave));
        mvc.perform(get("/api/v1/leaves/all")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].id").value(1));
        verify(scope, never()).visibleUserIds("leave:policy_manage");
    }

    @Test @WithMockUser(authorities = "leave:submit")
    void wrongOrAbsentMediaTypeIsClientError() throws Exception {
        mvc.perform(post("/api/v1/leaves/submit").contentType("application/json").content("{}"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("VAL_001"));
        mvc.perform(post("/api/v1/leaves/submit"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.success").value(false));
        verifyNoInteractions(requests);
    }
}
