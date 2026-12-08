package com.attendance.module.auth.controller;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrganizationCatalogSecurityTest {
    @Autowired private MockMvc mockMvc;
    @MockBean private BranchRepository branchRepository;
    @MockBean private DepartmentRepository departmentRepository;

    @Test
    void anonymousCannotReadCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/organization/catalog")).andExpect(status().isForbidden());
        verifyNoInteractions(branchRepository, departmentRepository);
    }

    @Test
    @WithMockUser(authorities = "user:read_own")
    void unrelatedGrantCannotReadCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/organization/catalog")).andExpect(status().isForbidden());
        verifyNoInteractions(branchRepository, departmentRepository);
    }

    @Test
    @WithMockUser(authorities = "org:read")
    void readGrantSeesOnlyCatalogFieldsEvenForSensitiveRecords() throws Exception {
        User manager = User.builder().email("manager@private.test").build();
        Branch parent = Branch.builder().id(1L).branchName("Trụ sở").status(AccountStatus.ACTIVE).build();
        Branch branch = Branch.builder().id(2L).branchCode("SECRET-BRANCH")
                .branchName("Chi nhánh Hà Nội").parent(parent).status(AccountStatus.ACTIVE)
                .address("Địa chỉ riêng").latitude(21.0).longitude(105.0)
                .allowedIpRanges("10.0.0.0/8").wifiSsid("private-wifi")
                .verificationMode("GPS_OR_IP").manager(manager).build();
        Department parentDepartment = Department.builder().id(3L).departmentName("Khối A")
                .status(AccountStatus.ACTIVE).build();
        Department department = Department.builder().id(4L).departmentCode("SECRET-DEPT")
                .departmentName("Phòng nhân sự").branch(branch).parent(parentDepartment)
                .status(AccountStatus.ACTIVE).domain("HR").description("Mô tả riêng")
                .manager(manager).build();
        when(branchRepository.findAll()).thenReturn(List.of(branch));
        when(departmentRepository.findAll()).thenReturn(List.of(department));

        mockMvc.perform(get("/api/v1/organization/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.keys()", containsInAnyOrder("branches", "departments")))
                .andExpect(jsonPath("$.data.branches.length()").value(1))
                .andExpect(jsonPath("$.data.branches[0].keys()", containsInAnyOrder(
                        "id", "branchName", "parentId", "status")))
                .andExpect(jsonPath("$.data.branches[0].id").value(2))
                .andExpect(jsonPath("$.data.branches[0].parentId").value(1))
                .andExpect(jsonPath("$.data.departments.length()").value(1))
                .andExpect(jsonPath("$.data.departments[0].keys()", containsInAnyOrder(
                        "id", "departmentName", "branchId", "parentId", "status", "domain")))
                .andExpect(jsonPath("$.data.departments[0].id").value(4))
                .andExpect(jsonPath("$.data.departments[0].domain").value("HR"))
                .andExpect(jsonPath("$.data.departments[0].branchId").value(2))
                .andExpect(jsonPath("$.data.departments[0].parentId").value(3));
    }

    @Test
    @WithMockUser(authorities = "user:onboard")
    void hrOnboardGrantCanReadMinimalCatalog() throws Exception {
        Branch branch = Branch.builder().id(2L).branchName("Chi nhánh Hà Nội").status(AccountStatus.ACTIVE).build();
        Department department = Department.builder().id(4L).departmentName("Phòng nhân sự")
                .branch(branch).status(AccountStatus.ACTIVE).domain("HR").build();
        when(branchRepository.findAll()).thenReturn(List.of(branch));
        when(departmentRepository.findAll()).thenReturn(List.of(department));

        mockMvc.perform(get("/api/v1/organization/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.branches.length()").value(1))
                .andExpect(jsonPath("$.data.departments.length()").value(1));
    }

    @Test
    @WithMockUser(authorities = "payroll:calculate")
    void payrollGrantCanReadMinimalCatalog() throws Exception {
        when(branchRepository.findAll()).thenReturn(List.of());
        when(departmentRepository.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/organization/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.branches.length()").value(0));
    }
}
