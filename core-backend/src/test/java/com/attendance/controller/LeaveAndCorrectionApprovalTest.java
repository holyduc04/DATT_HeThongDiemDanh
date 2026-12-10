package com.attendance.controller;

import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.ApprovalDecision;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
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
import com.attendance.module.system.service.AuditLogService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
    private EmployeeRequestRepository employeeRequestRepository;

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
    private ShiftRepository shiftRepository;

    @MockBean
    private OvertimePolicyService overtimePolicyService;

    @MockBean
    private AuditLogService auditLogService;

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
        EmployeeRequest ownLeave = EmployeeRequest.builder()
                .id(1L)
                .user(managerUser) // Người nộp là chính managerUser
                .requestType(EmployeeRequestType.LEAVE)
                .startDate(Date.valueOf(LocalDate.now().plusDays(1)))
                .endDate(Date.valueOf(LocalDate.now().plusDays(2)))
                .status(ApprovalStatus.PENDING)
                .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.LeavePayload(
                        LeavePayPolicy.NGHI_PHEP.value(), null, false, false, false, null, null, null, null, List.of())))
                .build();

        when(employeeRequestRepository.findByIdAndRequestTypeIn(
                1L, List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME)))
                .thenReturn(Optional.of(ownLeave));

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
        Shift assignedShift = Shift.builder().id(1L).shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift otShift = Shift.builder().id(2L).shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0)).build();
        UserShiftSchedule assignedSchedule = UserShiftSchedule.builder().id(30L)
                .user(employeeUser).shift(assignedShift).scheduleDate(Date.valueOf(overtimeDate)).build();
        EmployeeRequestPayload.LeavePayload otPayload = new EmployeeRequestPayload.LeavePayload(
                "OT", null, false, false, false, null,
                otShift.getId(),
                EmployeeRequestPayload.formatLocalDateTime(overtimeDate.atTime(22, 0)),
                EmployeeRequestPayload.formatLocalDateTime(overtimeDate.plusDays(1).atTime(0, 0)),
                List.of());
        EmployeeRequest empLeave = EmployeeRequest.builder()
                .id(2L)
                .user(employeeUser)
                .requestType(EmployeeRequestType.OVERTIME)
                .startDate(Date.valueOf(overtimeDate))
                .endDate(Date.valueOf(overtimeDate.plusDays(1)))
                .status(ApprovalStatus.PENDING)
                .payloadJson(EmployeeRequestPayload.toJson(otPayload))
                .build();

        when(employeeRequestRepository.findByIdAndRequestTypeIn(
                2L, List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME)))
                .thenReturn(Optional.of(empLeave));
        when(userRepository.findByIdForLeaveUpdate(employeeUser.getId())).thenReturn(Optional.of(employeeUser));
        when(shiftRepository.findById(otShift.getId())).thenReturn(Optional.of(otShift));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(employeeUser.getId()), any(), any()))
                .thenReturn(List.of(assignedSchedule));
        when(attendanceRepository.findByUserIdAndDateAndShiftId(
                employeeUser.getId(), Date.valueOf(overtimeDate), otShift.getId()))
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
        verify(employeeRequestRepository).save(empLeave);
        verify(dataScopeService).canAccessUser(employeeUser.getId(), "leave:approve_ot");
    }

    @Test
    @DisplayName("GET /api/v1/leaves/overtime-shifts lọc bỏ ca chính và các ca trùng giờ (kể cả ca đêm hôm trước)")
    @WithMockUser(authorities = {"leave:submit_own"})
    void testAvailableOvertimeShifts_FiltersOutMainAndOverlappingShifts() throws Exception {
        LocalDate targetDate = LocalDate.of(2026, 11, 5);
        when(authenticatedUserService.getCurrentUser()).thenReturn(employeeUser);

        Shift dayMainShift = Shift.builder().id(7L).shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift overlapMorning = Shift.builder().id(5L).shiftName("Ca ngày thử nghiệm")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(16, 0)).build();
        Shift overlapLate = Shift.builder().id(6L).shiftName("Ca muộn thử nghiệm")
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift validNightShift = Shift.builder().id(8L).shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0)).build();
        Shift earlyShiftBlockedByPrevNight = Shift.builder().id(9L).shiftName("Ca sáng sớm")
                .startTime(LocalTime.of(5, 0)).endTime(LocalTime.of(7, 30)).build();

        UserShiftSchedule todaySchedule = UserShiftSchedule.builder().id(31L)
                .user(employeeUser).shift(dayMainShift).scheduleDate(Date.valueOf(targetDate)).build();
        UserShiftSchedule prevDayNightSchedule = UserShiftSchedule.builder().id(32L)
                .user(employeeUser).shift(validNightShift).scheduleDate(Date.valueOf(targetDate.minusDays(1))).build();

        when(scheduleRepository.findByUserIdAndScheduleDateBetween(
                employeeUser.getId(), Date.valueOf(targetDate.minusDays(1)), Date.valueOf(targetDate.plusDays(1))))
                .thenReturn(List.of(todaySchedule, prevDayNightSchedule));
        when(shiftRepository.findAll()).thenReturn(List.of(
                dayMainShift, overlapMorning, overlapLate, validNightShift, earlyShiftBlockedByPrevNight));

        mockMvc.perform(get("/api/v1/leaves/overtime-shifts").param("date", targetDate.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(8))
                .andExpect(jsonPath("$.data[0].shiftName").value("Ca đêm"));
    }

    @Test
    @DisplayName("POST /api/v1/leaves/submit OT thành công với ca khác không trùng giờ và từ chối ca/giờ trùng hoặc ngoài khung ca")
    @WithMockUser(authorities = {"leave:submit_own"})
    void testSubmitOvertime_ValidatesNonOverlappingShiftAndHours() throws Exception {
        LocalDate targetDate = LocalDate.of(2026, 11, 5);
        when(authenticatedUserService.getCurrentUser()).thenReturn(employeeUser);
        when(userRepository.findById(employeeUser.getId())).thenReturn(Optional.of(employeeUser));
        when(userRepository.findByIdForLeaveUpdate(employeeUser.getId())).thenReturn(Optional.of(employeeUser));

        Shift dayMainShift = Shift.builder().id(7L).shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift overlapShift = Shift.builder().id(6L).shiftName("Ca muộn thử nghiệm")
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift nightShift = Shift.builder().id(8L).shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0)).build();

        UserShiftSchedule todaySchedule = UserShiftSchedule.builder().id(40L)
                .user(employeeUser).shift(dayMainShift).scheduleDate(Date.valueOf(targetDate)).build();
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(
                eq(employeeUser.getId()), any(), any())).thenReturn(List.of(todaySchedule));
        when(shiftRepository.findById(7L)).thenReturn(Optional.of(dayMainShift));
        when(shiftRepository.findById(6L)).thenReturn(Optional.of(overlapShift));
        when(shiftRepository.findById(8L)).thenReturn(Optional.of(nightShift));
        when(employeeRequestRepository.save(any(EmployeeRequest.class))).thenAnswer(inv -> {
            EmployeeRequest saved = inv.getArgument(0);
            saved.setId(901L);
            return saved;
        });

        // 1. Thành công: chọn trọn Ca đêm 8 tiếng (22:00 - 06:00 hôm sau)
        mockMvc.perform(post("/api/v1/leaves/submit")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .param("requestKind", "OVERTIME")
                        .param("startDate", "2026-11-05")
                        .param("endDate", "2026-11-06")
                        .param("otShiftId", "8")
                        .param("otStartAt", "2026-11-05T22:00:00")
                        .param("otEndAt", "2026-11-06T06:00:00")
                        .param("reason", "Trực vận hành trọn ca đêm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.otShiftId").value(8))
                .andExpect(jsonPath("$.data.otStartAt").value("2026-11-05T22:00:00"))
                .andExpect(jsonPath("$.data.otEndAt").value("2026-11-06T06:00:00"));

        // 1b. Thành công: không truyền otStartAt/otEndAt/endDate -> backend tự lấy trọn khung giờ Ca đêm
        mockMvc.perform(post("/api/v1/leaves/submit")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .param("requestKind", "OVERTIME")
                        .param("startDate", "2026-11-05")
                        .param("otShiftId", "8")
                        .param("reason", "Đăng ký theo trọn ca"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.otShiftId").value(8))
                .andExpect(jsonPath("$.data.otStartAt").value("2026-11-05T22:00:00"))
                .andExpect(jsonPath("$.data.otEndAt").value("2026-11-06T06:00:00"));

        // 2. Từ chối: chọn trùng ca chính đã phân
        mockMvc.perform(post("/api/v1/leaves/submit")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .param("requestKind", "OVERTIME")
                        .param("startDate", "2026-11-05")
                        .param("endDate", "2026-11-05")
                        .param("otShiftId", "7")
                        .param("otStartAt", "2026-11-05T10:00:00")
                        .param("otEndAt", "2026-11-05T12:00:00")
                        .param("reason", "Tăng ca sai ca chính"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Ca làm thêm không được trùng với ca chính")));

        // 3. Từ chối: chọn ca khác nhưng khung giờ trùng ca chính
        mockMvc.perform(post("/api/v1/leaves/submit")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .param("requestKind", "OVERTIME")
                        .param("startDate", "2026-11-05")
                        .param("endDate", "2026-11-05")
                        .param("otShiftId", "6")
                        .param("otStartAt", "2026-11-05T14:00:00")
                        .param("otEndAt", "2026-11-05T16:00:00")
                        .param("reason", "Tăng ca trùng khung giờ ca chính"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("trùng với ca chính")));

        // 4. Từ chối: khoảng giờ OT nằm ngoài khung giờ của Ca đêm (18:00-20:00)
        mockMvc.perform(post("/api/v1/leaves/submit")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .param("requestKind", "OVERTIME")
                        .param("startDate", "2026-11-05")
                        .param("endDate", "2026-11-05")
                        .param("otShiftId", "8")
                        .param("otStartAt", "2026-11-05T18:00:00")
                        .param("otEndAt", "2026-11-05T20:00:00")
                        .param("reason", "Ngoài khung ca đêm"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("nằm trong khung giờ của ca làm thêm")));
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

        EmployeeRequest ownCorrection = EmployeeRequest.builder()
                .id(1L)
                .user(managerUser)
                .requestType(EmployeeRequestType.ATTENDANCE_CORRECTION)
                .attendance(ownAttendance)
                .startDate(ownAttendance.getDate())
                .endDate(ownAttendance.getDate())
                .status(ApprovalStatus.PENDING)
                .build();

        when(employeeRequestRepository.findByIdAndRequestType(1L, EmployeeRequestType.ATTENDANCE_CORRECTION))
                .thenReturn(Optional.of(ownCorrection));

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

        EmployeeRequestPayload.ShiftChangePayload ownPayload = new EmployeeRequestPayload.ShiftChangePayload(
                null, null, currentShift.getId(), currentShift.getShiftName(),
                reqShift.getId(), reqShift.getShiftName(), EmployeeRequestPayload.formatShiftTime(reqShift),
                null, true, null, null, null, null);
        Date targetDate = Date.valueOf(LocalDate.now().plusDays(2));
        EmployeeRequest ownRequest = EmployeeRequest.builder()
                .id(5L)
                .user(managerUser) // Chính manager nộp
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(targetDate)
                .endDate(targetDate)
                .status(ApprovalStatus.PENDING)
                .payloadJson(EmployeeRequestPayload.toJson(ownPayload))
                .build();

        when(employeeRequestRepository.findByIdAndRequestType(5L, EmployeeRequestType.SHIFT_CHANGE))
                .thenReturn(Optional.of(ownRequest));

        mockMvc.perform(post("/api/v1/shift-requests/5/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("không được tự duyệt")));
        verify(employeeRequestRepository, never()).save(any());
        verify(approvalDecisionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đổi ca 2 người: Quản lý không thể duyệt nếu đồng nghiệp chưa chấp thuận (peerAccepted = false)")
    @WithMockUser(authorities = {"shift:swap_approve"})
    void testApproveShiftChange_PeerNotAccepted_BadRequest() throws Exception {
        Shift currentShift = Shift.builder().id(1L).shiftName("Ca Sang").startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).build();
        Shift reqShift = Shift.builder().id(2L).shiftName("Ca Chieu").startTime(LocalTime.of(13, 0)).endTime(LocalTime.of(21, 0)).build();

        EmployeeRequestPayload.ShiftChangePayload swapPayload = new EmployeeRequestPayload.ShiftChangePayload(
                300L, "Peer B", currentShift.getId(), currentShift.getShiftName(),
                reqShift.getId(), reqShift.getShiftName(), EmployeeRequestPayload.formatShiftTime(reqShift),
                null, false, null, null, null, null);
        Date targetDate = Date.valueOf(LocalDate.now().plusDays(2));
        EmployeeRequest swapRequest = EmployeeRequest.builder()
                .id(6L)
                .user(employeeUser)
                .requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(targetDate)
                .endDate(targetDate)
                .status(ApprovalStatus.PENDING)
                .payloadJson(EmployeeRequestPayload.toJson(swapPayload))
                .build();

        when(employeeRequestRepository.findByIdAndRequestType(6L, EmployeeRequestType.SHIFT_CHANGE))
                .thenReturn(Optional.of(swapRequest));

        mockMvc.perform(post("/api/v1/shift-requests/6/approve"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("chưa xác nhận")));
    }
}
