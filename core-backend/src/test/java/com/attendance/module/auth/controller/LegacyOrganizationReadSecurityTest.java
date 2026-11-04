package com.attendance.module.auth.controller;

import com.attendance.module.auth.service.BranchService;
import com.attendance.module.auth.service.DepartmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LegacyOrganizationReadSecurityTest {
    private static final String[] RICH_GETS = {
            "/api/v1/branches", "/api/v1/branches/tree", "/api/v1/branches/1",
            "/api/v1/branches/1/departments", "/api/v1/departments", "/api/v1/departments/1"
    };
    private static final String MEMBERS = "/api/v1/departments/1/members";

    @Autowired private MockMvc mockMvc;
    @Autowired private BranchController branchController;
    @Autowired private DepartmentController departmentController;
    @MockBean private BranchService branchService;
    @MockBean private DepartmentService departmentService;

    @Test
    void anonymousCannotReadAnyRichOrganizationEndpoint() throws Exception {
        for (String path : RICH_GETS) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
        mockMvc.perform(get(MEMBERS)).andExpect(status().isForbidden());
        verifyNoInteractions(branchService, departmentService);
    }

    @Test
    @WithMockUser(authorities = "schedule:read")
    void unrelatedGrantCannotReadAnyRichOrganizationEndpoint() throws Exception {
        for (String path : RICH_GETS) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
        mockMvc.perform(get(MEMBERS)).andExpect(status().isForbidden());
        verifyNoInteractions(branchService, departmentService);
    }

    @Test
    @WithMockUser(authorities = "org:read")
    void catalogGrantCannotReadRichOrganizationEndpointsAtHttpOrMethodBoundary() throws Exception {
        assertThrows(AccessDeniedException.class, () -> branchController.getBranches(false));
        assertThrows(AccessDeniedException.class, () -> departmentController.getDepartments(null, false));
        assertThrows(AccessDeniedException.class, () -> departmentController.getDepartmentMembers(1L));
        for (String path : RICH_GETS) {
            mockMvc.perform(get(path)).andExpect(status().isForbidden());
        }
        mockMvc.perform(get(MEMBERS)).andExpect(status().isForbidden());
        verifyNoInteractions(branchService, departmentService);
    }

    @Test
    @WithMockUser(authorities = "org:write")
    void organizationWriterCanReadRichStructureButNotMembers() throws Exception {
        assertThrows(AccessDeniedException.class, () -> departmentController.getDepartmentMembers(1L));
        for (String path : RICH_GETS) {
            mockMvc.perform(get(path)).andExpect(status().isOk());
        }
        mockMvc.perform(get(MEMBERS)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "user:read")
    void userReaderAloneCannotReadMembers() throws Exception {
        assertThrows(AccessDeniedException.class, () -> departmentController.getDepartmentMembers(1L));
        mockMvc.perform(get(MEMBERS)).andExpect(status().isForbidden());
        verifyNoInteractions(branchService, departmentService);
    }

    @Test
    @WithMockUser(authorities = {"org:write", "user:read"})
    void bothGrantsCanReadMembers() throws Exception {
        departmentController.getDepartmentMembers(1L);
        mockMvc.perform(get(MEMBERS)).andExpect(status().isOk());
    }
}