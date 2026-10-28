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
        when(dataScopeService.canAccessUser(anyLong())).thenReturn(true);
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
    @WithMockUser(authorities = {"leave:approve"})
    void testApprove_LeaveRequest_Success_RecordsDecision() throws Exception {
        LeaveRequest empLeave = LeaveRequest.builder()
                .id(2L)
                .user(employeeUser)
                .type("OT")
                .startDate(Date.valueOf(LocalDate.now().plusDays(1)))
                .endDate(Date.valueOf(LocalDate.now().plusDays(1)))
                .status(ApprovalStatus.PENDING)
                .build();

        when(leaveRequestRepository.findById(2L)).thenReturn(Optional.of(empLeave));

        mockMvc.perform(put("/api/v1/leaves/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(approvalDecisionRepository, times(1)).save(any(ApprovalDecision.class));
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
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("không được tự phê duyệt")));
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
