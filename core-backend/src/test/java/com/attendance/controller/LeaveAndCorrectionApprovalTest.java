package com.attendance.controller;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceCorrection;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.ShiftChangeRequest;
import com.attendance.module.schedule.repository.ShiftChangeRequestRepository;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.leave.service.OvertimePolicyService;
import jakarta.persistence.EntityManager;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.enums.UserRole;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.service.WorkingDayService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class LeaveAndCorrectionApprovalTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuthenticatedUserService authenticatedUserService;

    @MockBean
    private DataScopeService dataScopeService;

    @MockBean
    private LeaveRequestRepository leaveRequestRepository;

    @MockBean
    private AttendanceCorrectionRepository correctionRepository;

    @MockBean
    private ShiftChangeRequestRepository shiftChangeRequestRepository;

    @MockBean
    private AttendanceRepository attendanceRepository;

    @MockBean
    private UserRepository userRepository;

    @MockBean
    private ApprovalDecisionRepository approvalDecisionRepository;

    @MockBean
    private WorkingDayService workingDayService;

    @MockBean
    private LateRequestIntakeService lateRequestIntakeService;

    @MockBean
    private TimesheetRequestGateService timesheetRequestGateService;

    @MockBean
    private UserShiftScheduleRepository scheduleRepository;

    @MockBean
    private OvertimePolicyService overtimePolicyService;

    // Only replace the EntityManager intended for ordinary bean injection. Spring
    // Data's separately qualified repository EntityManager is not replaced.
    // PendingApprovalReadIntegrationTest uses neither this mock nor mocked repos.
    @MockBean(name = "jpaSharedEM_AWC_entityManagerFactory")
    private EntityManager controllerEntityManager;

    private User managerUser;
    private User employeeUser;

    @BeforeEach
    void setUp() {
        managerUser = User.builder()
                .id(100L)
                .fullName("Manager Nguyen")
                .email("manager@example.com")
                .role(UserRole.MANAGER.value())
                .build();

        employeeUser = User.builder()
                .id(200L)
                .fullName("Employee Tran")
                .email("employee@example.com")
                .role(UserRole.EMPLOYEE.value())
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(managerUser);
        when(dataScopeService.currentTenantId()).thenReturn(1L);
        when(dataScopeService.canAccessUser(employeeUser.getId(), "leave:approve_ot")).thenReturn(true);
        when(dataScopeService.canAccessUser(anyLong(), eq("shift:swap_approve"))).thenReturn(true);
    }

    @Test
    @DisplayName("Cấm tự duyệt đơn nghỉ phép: Người nộp đơn là chính mình sẽ bị ném lỗi 403 Forbidden")
    @WithMockUser(authorities = {"leave:approve"})
    void testSelfApproval_LeaveRequest_Forbidden() throws Exception {
        LeaveRequest ownLeave = LeaveRequest.builder()
                .id(1L)
                .user(managerUser) // Người nộp là chính managerUser
                .type(LeavePayPolicy.NGHI_PHEP.value())
                .startDate(Date.valueOf(LocalDate.now().plusDays(1)))
                .endDate(Date.valueOf(LocalDate.now().plusDays(2)))
                .status(ApprovalStatus.PENDING)
                .build();

        when(leaveRequestRepository.findById(1L)).thenReturn(Optional.of(ownLeave));

        mockMvc.perform(put("/api/v1/leaves/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("không được tự phê duyệt")));

        verify(approvalDecisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Duyệt đơn nghỉ phép của nhân viên khác thành công và ghi nhận ApprovalDecision")
    @WithMockUser(authorities = {"leave:approve_ot"})
    void testApprove_LeaveRequest_Success_RecordsDecision() throws Exception {
        LocalDate overtimeDate = LocalDate.of(2026, 11, 5);
        Shift assignedShift = Shift.builder().id(1L).shiftName("Synthetic Shift")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        UserShiftSchedule assignedSchedule = UserShiftSchedule.builder().id(30L)
                .user(employeeUser).shift(assignedShift).scheduleDate(Date.valueOf(overtimeDate)).build();
        LeaveRequest empLeave = LeaveRequest.builder()
                .id(2L)
                .user(employeeUser)
                .type("OT")
                .requestKind("OVERTIME")
                .startDate(Date.valueOf(overtimeDate))
                .endDate(Date.valueOf(overtimeDate))
                .otShiftId(assignedShift.getId())
                .otStartAt(overtimeDate.atTime(17, 0))
                .otEndAt(overtimeDate.atTime(19, 0))
                .status(ApprovalStatus.PENDING)
                .build();

        when(leaveRequestRepository.findById(2L)).thenReturn(Optional.of(empLeave));
        when(userRepository.findByIdForLeaveUpdate(employeeUser.getId())).thenReturn(Optional.of(employeeUser));
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(
                employeeUser.getId(), Date.valueOf(overtimeDate), assignedShift.getId()))
                .thenReturn(Optional.of(assignedSchedule));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(employeeUser.getId()), any(), any()))
                .thenReturn(List.of(assignedSchedule));
        when(overtimePolicyService.dayType(overtimeDate)).thenReturn("WORKDAY");
        when(attendanceRepository.findByUserIdAndDateAndShiftId(
                employeeUser.getId(), Date.valueOf(overtimeDate), assignedShift.getId()))
                .thenReturn(Optional.empty());

        mockMvc.perform(put("/api/v1/leaves/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        var decisionCaptor = org.mockito.ArgumentCaptor.forClass(ApprovalDecision.class);
        verify(approvalDecisionRepository).save(decisionCaptor.capture());
        var decision = decisionCaptor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("LEAVE", decision.getRequestType());
        org.junit.jupiter.api.Assertions.assertEquals(2L, decision.getRequestId());
        org.junit.jupiter.api.Assertions.assertEquals(managerUser.getId(), decision.getApproverId());
        org.junit.jupiter.api.Assertions.assertEquals("APPROVED", decision.getDecision());
        org.junit.jupiter.api.Assertions.assertEquals(ApprovalStatus.APPROVED, empLeave.getStatus());
        verify(leaveRequestRepository).save(empLeave);
        verify(dataScopeService).canAccessUser(employeeUser.getId(), "leave:approve_ot");
    }

    @Test
    @DisplayName("Cấm tự duyệt yêu cầu sửa công: Người làm bản ghi công là chính mình sẽ bị ném 403")
    @WithMockUser(authorities = {"correction:approve"})
    void testSelfApproval_Correction_Forbidden() throws Exception {
        Attendance ownAttendance = Attendance.builder()
                .id(10L)
                .user(managerUser)
                .date(Date.valueOf(LocalDate.now()))
                .build();

        AttendanceCorrection ownCorrection = AttendanceCorrection.builder()
                .id(1L)
                .user(managerUser)
                .attendance(ownAttendance)
                .status(ApprovalStatus.PENDING)
                .build();

        when(correctionRepository.findById(1L)).thenReturn(Optional.of(ownCorrection));

        mockMvc.perform(post("/api/v1/corrections/1/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("không được tự phê duyệt")));

        verify(approvalDecisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Cấm tự duyệt đơn đổi ca của chính mình")
    @WithMockUser(authorities = {"shift:swap_approve"})
    void testSelfApproval_ShiftChange_Forbidden() throws Exception {
        Shift currentShift = Shift.builder().id(1L).shiftName("Ca Sang").startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift reqShift = Shift.builder().id(2L).shiftName("Ca Chieu").startTime(LocalTime.of(13, 0)).endTime(LocalTime.of(21, 0)).build();

        ShiftChangeRequest ownRequest = ShiftChangeRequest.builder()
                .id(5L)
                .user(managerUser) // Chính manager nộp
                .currentShift(currentShift)
                .requestedShift(reqShift)
                .targetDate(Date.valueOf(LocalDate.now().plusDays(2)))
                .status(ApprovalStatus.PENDING)
                .peerAccepted(true)
                .build();

        when(shiftChangeRequestRepository.findById(5L)).thenReturn(Optional.of(ownRequest));

        mockMvc.perform(post("/api/v1/shift-requests/5/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("không được tự duyệt")));
        verify(shiftChangeRequestRepository, never()).save(any());
        verify(approvalDecisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đổi ca 2 người: Quản lý không thể duyệt nếu đồng nghiệp chưa chấp thuận (peerAccepted = false)")
    @WithMockUser(authorities = {"shift:swap_approve"})
    void testApproveShiftChange_PeerNotAccepted_BadRequest() throws Exception {
        Shift currentShift = Shift.builder().id(1L).shiftName("Ca Sang").startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift reqShift = Shift.builder().id(2L).shiftName("Ca Chieu").startTime(LocalTime.of(13, 0)).endTime(LocalTime.of(21, 0)).build();

        ShiftChangeRequest swapRequest = ShiftChangeRequest.builder()
                .id(6L)
                .user(employeeUser)
                .targetUser(User.builder().id(300L).fullName("Peer B").build())
                .currentShift(currentShift)
                .requestedShift(reqShift)
                .targetDate(Date.valueOf(LocalDate.now().plusDays(2)))
                .status(ApprovalStatus.PENDING)
                .peerAccepted(false) // Chưa chấp thuận
                .build();

        when(shiftChangeRequestRepository.findById(6L)).thenReturn(Optional.of(swapRequest));

        mockMvc.perform(post("/api/v1/shift-requests/6/approve"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("chưa xác nhận")));
    }
}
