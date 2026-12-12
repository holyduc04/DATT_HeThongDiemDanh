package com.attendance.module.attendance.controller;

import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.TimesheetDeptConfirmation;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.dto.TimesheetDeptConfirmationDTO;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.TimesheetDeptConfirmationRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.attendance.service.TimesheetDraftService;
import com.attendance.module.attendance.service.TimesheetService;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.config.SecurityConfig;
import com.attendance.security.JwtAuthenticationFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@WebMvcTest(controllers = TimesheetController.class, excludeFilters = @ComponentScan.Filter(
        type = FilterType.ASSIGNABLE_TYPE, classes = {SecurityConfig.class, JwtAuthenticationFilter.class}))
@ActiveProfiles("test")
@Import(TimesheetControllerScopeTest.MethodSecurity.class)
@WithMockUser(authorities = {"timesheet:confirm_dept", "timesheet:reject_dept", "timesheet:lock_company", "timesheet:unlock", "timesheet:read_locked"})
class TimesheetControllerScopeTest {
    @TestConfiguration
    @EnableMethodSecurity
    static class MethodSecurity {}

    @MockBean private TimesheetService timesheetService;
    @MockBean private TimesheetPeriodRepository periodRepository;
    @MockBean private TimesheetDeptConfirmationRepository confirmationRepository;
    @MockBean private TimesheetLineRepository lineRepository;
    @MockBean private AuthenticatedUserService authenticatedUserService;
    @MockBean private DataScopeService dataScopeService;
    @MockBean private DepartmentRepository departmentRepository;
    @MockBean private UserRepository userRepository;
    @MockBean private TimesheetDraftService draftService;
    @Autowired private TimesheetController controller;
    @Autowired private MockMvc mockMvc;

    @Test
    @WithMockUser(authorities = "user:read_own")
    void httpGetRequiresTimesheetAuthority() throws Exception {
        mockMvc.perform(get("/api/v1/timesheets/period").param("month", "11").param("year", "2026"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(periodRepository, departmentRepository);
    }

    @Test
    @WithMockUser(authorities = "timesheet:confirm_dept")
    void httpGetWithGrantAndVisibleScopeSucceeds() throws Exception {
        when(periodRepository.findByMonthAndYear(11, 2026)).thenReturn(Optional.empty());
        when(departmentRepository.findAll()).thenReturn(List.of(Department.builder().id(11L).build()));
        when(dataScopeService.canAccessDepartment(11L, "timesheet:confirm_dept")).thenReturn(true);
        mockMvc.perform(get("/api/v1/timesheets/period").param("month", "11").param("year", "2026"))
                .andExpect(status().isOk());
        verifyNoInteractions(timesheetService);
    }

    @Test
    @WithMockUser(authorities = "timesheet:confirm_dept")
    void httpPostCreateRequiresLockCompanyAuthority() throws Exception {
        mockMvc.perform(post("/api/v1/timesheets/periods").with(csrf())
                        .param("month", "11").param("year", "2026"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(timesheetService, departmentRepository);
    }

    @Test
    @WithMockUser(authorities = "timesheet:read_locked")
    void httpReadLockedGrantAllowsLockedButDeniesDraftWithSameScope() throws Exception {
        TimesheetPeriod draft = TimesheetPeriod.builder().id(7L).month(11).year(2026)
                .status(TimesheetPeriodStatus.OPEN).currentRevision(2).build();
        TimesheetPeriod locked = TimesheetPeriod.builder().id(7L).month(11).year(2026)
                .status(TimesheetPeriodStatus.LOCKED).currentRevision(2).build();
        when(periodRepository.findByMonthAndYear(11, 2026))
                .thenReturn(Optional.of(draft), Optional.of(locked));
        when(periodRepository.findById(7L))
                .thenReturn(Optional.of(draft), Optional.of(draft), Optional.of(locked), Optional.of(locked));
        when(departmentRepository.findAll()).thenReturn(List.of(Department.builder().id(11L).build()));
        when(dataScopeService.canAccessDepartment(anyLong(), anyString())).thenAnswer(invocation ->
                invocation.getArgument(0, Long.class) == 11L
                        && "timesheet:read_locked".equals(invocation.getArgument(1, String.class)));

        mockMvc.perform(get("/api/v1/timesheets/period").param("month", "11").param("year", "2026"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/timesheets/periods/7/confirmations"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/timesheets/periods/7/lines"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/timesheets/period").param("month", "11").param("year", "2026"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/timesheets/periods/7/confirmations"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/timesheets/periods/7/lines"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(authorities = "timesheet:read_locked")
    void httpConfirmationsNeverExposeAnotherDepartment() throws Exception {
        when(periodRepository.findById(7L)).thenReturn(Optional.of(
                TimesheetPeriod.builder().id(7L).status(TimesheetPeriodStatus.LOCKED)
                        .currentRevision(2).build()));
        when(departmentRepository.findAll()).thenReturn(List.of(
                Department.builder().id(11L).build(), Department.builder().id(22L).build()));
        when(dataScopeService.canAccessDepartment(anyLong(), anyString())).thenAnswer(invocation ->
                invocation.getArgument(0, Long.class) == 11L
                        && "timesheet:read_locked".equals(invocation.getArgument(1, String.class)));
        when(confirmationRepository.findByPeriodIdAndRevisionNumber(7L, 2)).thenReturn(List.of(
                TimesheetDeptConfirmation.builder().departmentId(11L).build(),
                TimesheetDeptConfirmation.builder().departmentId(22L).build()));

        mockMvc.perform(get("/api/v1/timesheets/periods/7/confirmations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].departmentId").value(11));
    }

    @Test
    @WithMockUser(authorities = "timesheet:read_locked")
    void httpLinesNeverExposeAnotherDepartment() throws Exception {
        when(periodRepository.findById(7L)).thenReturn(Optional.of(
                TimesheetPeriod.builder().id(7L).status(TimesheetPeriodStatus.LOCKED)
                        .currentRevision(2).build()));
        when(departmentRepository.findAll()).thenReturn(List.of(
                Department.builder().id(11L).build(), Department.builder().id(22L).build()));
        when(dataScopeService.canAccessDepartment(anyLong(), anyString())).thenAnswer(invocation ->
                invocation.getArgument(0, Long.class) == 11L
                        && "timesheet:read_locked".equals(invocation.getArgument(1, String.class)));
        when(lineRepository.findByPeriodIdAndRevisionNumber(7L, 2)).thenReturn(List.of(
                TimesheetLine.builder().departmentId(11L).userId(101L).build(),
                TimesheetLine.builder().departmentId(22L).userId(202L).build()));

        mockMvc.perform(get("/api/v1/timesheets/periods/7/lines"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].departmentId").value(11));
    }

    @Test
    void getPeriodDoesNotCreateDraftAndRequiresVisibleDepartment() {
        Department department = Department.builder().id(11L).departmentName("Engineering").build();
        TimesheetPeriod period = TimesheetPeriod.builder().id(7L).month(11).year(2026)
                .status(TimesheetPeriodStatus.OPEN).currentRevision(1).build();
        when(periodRepository.findByMonthAndYear(11, 2026)).thenReturn(Optional.of(period));
        when(departmentRepository.findAll()).thenReturn(List.of(department));
        when(dataScopeService.canAccessDepartment(11L, "timesheet:confirm_dept")).thenReturn(true);

        var response = controller.getPeriod(11, 2026);

        assertThat(response.getBody().getData().id()).isEqualTo(7L);
        verify(timesheetService, never()).getOrCreatePeriod(anyLong(), anyInt(), anyInt());
    }

    @Test
    void missingPeriodReturnsNoMetadataWithoutWritingAnything() {
        when(periodRepository.findByMonthAndYear(11, 2026)).thenReturn(Optional.empty());
        when(departmentRepository.findAll()).thenReturn(List.of(Department.builder().id(11L).build()));
        when(dataScopeService.canAccessDepartment(11L, "timesheet:confirm_dept")).thenReturn(true);

        assertThat(controller.getPeriod(11, 2026).getBody().getData()).isNull();
        verify(periodRepository, never()).save(any());
        verifyNoInteractions(timesheetService, confirmationRepository, lineRepository);
    }

    @Test
    void periodWithoutVisibleDepartmentIsDenied() {
        when(periodRepository.findByMonthAndYear(11, 2026)).thenReturn(Optional.empty());
        when(departmentRepository.findAll()).thenReturn(List.of(Department.builder().id(11L).build()));

        assertThatThrownBy(() -> controller.getPeriod(11, 2026))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FORBIDDEN);
        verifyNoInteractions(timesheetService, confirmationRepository, lineRepository);
    }

    @Test
    void confirmationsIncludeOnlyVisibleDepartment() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(7L).status(TimesheetPeriodStatus.LOCKED)
                .currentRevision(2).build();
        when(periodRepository.findById(7L)).thenReturn(Optional.of(period));
        when(departmentRepository.findAll()).thenReturn(List.of(
                Department.builder().id(11L).build(), Department.builder().id(22L).build()));
        when(dataScopeService.canAccessDepartment(anyLong(), anyString())).thenAnswer(invocation ->
                invocation.getArgument(0, Long.class) == 11L
                        && "timesheet:read_locked".equals(invocation.getArgument(1, String.class)));
        when(confirmationRepository.findByPeriodIdAndRevisionNumber(7L, 2)).thenReturn(List.of(
                TimesheetDeptConfirmation.builder().departmentId(11L).build(),
                TimesheetDeptConfirmation.builder().departmentId(22L).build()));

        var confirmations = controller.getConfirmations(7L).getBody().getData();

        assertThat(confirmations).extracting(TimesheetDeptConfirmationDTO::getDepartmentId).containsExactly(11L);
    }

    @Test
    void confirmationsEnrichDepartmentBranchAndConfirmerName() {
        Branch branch = Branch.builder().id(1L).branchName("Trụ sở chính").build();
        User confirmer = User.builder().id(50L).fullName("Đặng Hồng Nhung").build();
        Department dept = Department.builder().id(11L).departmentName("Phòng Nhân sự").branch(branch).manager(confirmer).build();
        TimesheetPeriod period = TimesheetPeriod.builder().id(7L).status(TimesheetPeriodStatus.LOCKED)
                .currentRevision(2).build();

        when(periodRepository.findById(7L)).thenReturn(Optional.of(period));
        when(departmentRepository.findAll()).thenReturn(List.of(dept));
        when(departmentRepository.findByIdInWithBranch(anyCollection())).thenReturn(List.of(dept));
        when(userRepository.findAllById(anyCollection())).thenReturn(List.of(confirmer));
        when(dataScopeService.canAccessDepartment(11L, "timesheet:read_locked")).thenReturn(true);
        when(confirmationRepository.findByPeriodIdAndRevisionNumber(7L, 2)).thenReturn(List.of(
                TimesheetDeptConfirmation.builder().id(99L).periodId(7L).revisionNumber(2)
                        .departmentId(11L).confirmedBy(50L).build()));

        var confirmations = controller.getConfirmations(7L).getBody().getData();

        assertThat(confirmations).hasSize(1);
        TimesheetDeptConfirmationDTO dto = confirmations.get(0);
        assertThat(dto.getDepartmentId()).isEqualTo(11L);
        assertThat(dto.getDepartmentName()).isEqualTo("Phòng Nhân sự");
        assertThat(dto.getBranchId()).isEqualTo(1L);
        assertThat(dto.getBranchName()).isEqualTo("Trụ sở chính");
        assertThat(dto.getManagerId()).isEqualTo(50L);
        assertThat(dto.getManagerName()).isEqualTo("Đặng Hồng Nhung");
        assertThat(dto.getConfirmedByName()).isEqualTo("Đặng Hồng Nhung");
    }

    @Test
    @WithMockUser(authorities = "timesheet:read_locked")
    void httpReadLockedGrantReceivesEmptyPeriodWhenNotCreatedYet() throws Exception {
        when(periodRepository.findByMonthAndYear(12, 2026)).thenReturn(Optional.empty());
        when(departmentRepository.findAll()).thenReturn(List.of(Department.builder().id(11L).build()));
        when(dataScopeService.canAccessDepartment(anyLong(), anyString())).thenAnswer(invocation ->
                invocation.getArgument(0, Long.class) == 11L
                        && "timesheet:read_locked".equals(invocation.getArgument(1, String.class)));

        mockMvc.perform(get("/api/v1/timesheets/period").param("month", "12").param("year", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());
        verifyNoInteractions(timesheetService);
    }

    @Test
    void readLockedGrantCannotReadDraftPeriod() {
        when(periodRepository.findByMonthAndYear(11, 2026)).thenReturn(Optional.of(
                TimesheetPeriod.builder().id(7L).status(TimesheetPeriodStatus.OPEN).build()));
        when(departmentRepository.findAll()).thenReturn(List.of(Department.builder().id(11L).build()));
        when(dataScopeService.canAccessDepartment(anyLong(), anyString())).thenAnswer(invocation ->
                invocation.getArgument(0, Long.class) == 11L
                        && "timesheet:read_locked".equals(invocation.getArgument(1, String.class)));

        assertThatThrownBy(() -> controller.getPeriod(11, 2026))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FORBIDDEN);
    }

    @Test
    void draftPreviewRequiresDepartmentScopedDraftGrant() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(7L).status(TimesheetPeriodStatus.OPEN).build();
        when(periodRepository.findById(7L)).thenReturn(Optional.of(period));
        when(dataScopeService.canAccessDepartment(11L, "timesheet:confirm_dept")).thenReturn(true);
        TimesheetDepartmentDraftDTO preview = mock(TimesheetDepartmentDraftDTO.class);
        when(draftService.preview(period, 11L)).thenReturn(preview);

        assertThat(controller.getDepartmentDraft(7L, 11L).getBody().getData()).isSameAs(preview);
        assertThatThrownBy(() -> controller.getDepartmentDraft(7L, 22L))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FORBIDDEN);
        verify(draftService).preview(period, 11L);
        verifyNoMoreInteractions(draftService);
    }

    @Test
    void createPeriodRequiresCompanyWideScope() {
        when(departmentRepository.findAll()).thenReturn(List.of(
                Department.builder().id(11L).build(), Department.builder().id(22L).build()));
        when(dataScopeService.canAccessDepartment(11L, "timesheet:lock_company")).thenReturn(true);

        assertThatThrownBy(() -> controller.createPeriod(11, 2026))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FORBIDDEN);
        verifyNoInteractions(timesheetService);

        when(dataScopeService.canAccessDepartment(22L, "timesheet:lock_company")).thenReturn(true);
        when(dataScopeService.currentTenantId()).thenReturn(10L);
        TimesheetPeriod created = TimesheetPeriod.builder().id(7L).build();
        when(timesheetService.getOrCreatePeriod(10L, 11, 2026)).thenReturn(created);
        assertThat(controller.createPeriod(11, 2026).getBody().getData()).isSameAs(created);
    }

    @Test
    void getLinesReturnsOnlyDepartmentsVisibleToCurrentGrant() {
        TimesheetPeriod period = TimesheetPeriod.builder().id(7L).month(11).year(2026)
                .status(TimesheetPeriodStatus.LOCKED).currentRevision(2).build();
        when(periodRepository.findById(7L)).thenReturn(Optional.of(period));
        Department visible = Department.builder().id(11L).departmentName("Engineering").build();
        Department hidden = Department.builder().id(22L).departmentName("Sales").build();
        when(departmentRepository.findAll()).thenReturn(List.of(visible, hidden));
        when(dataScopeService.canAccessDepartment(anyLong(), anyString())).thenAnswer(invocation ->
                invocation.getArgument(0, Long.class) == 11L
                        && "timesheet:read_locked".equals(invocation.getArgument(1, String.class)));
        when(lineRepository.findByPeriodIdAndRevisionNumber(7L, 2)).thenReturn(List.of(
                TimesheetLine.builder().periodId(7L).revisionNumber(2).userId(101L).departmentId(11L).build(),
                TimesheetLine.builder().periodId(7L).revisionNumber(2).userId(202L).departmentId(22L).build()));

        var response = controller.getLines(7L);

        assertThat(response.getBody().getData()).hasSize(1);
        assertThat(response.getBody().getData().get(0).getDepartmentId()).isEqualTo(11L);
    }
}
