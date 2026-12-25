package com.attendance.module.attendance.controller;

import com.attendance.enums.AttendanceLifecycleState;
import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.AttendanceVerifyMethod;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.dto.RemoteCheckInRequest;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.attendance.statemachine.*;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.RequestWithdrawalService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.EmailService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RemoteAttendanceWorkflowTest {

    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceService attendanceService;
    @Mock private AuthenticatedUserService authenticatedUserService;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private EmailService emailService;
    @Mock private DataScopeService dataScopeService;
    @Mock private TimesheetRequestGateService requestGate;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private AttendanceLogRepository attendanceLogRepository;
    @Mock private UserRepository userRepository;
    @Mock private ApprovalDecisionRepository approvalDecisionRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private LateRequestIntakeService lateRequestIntakeService;
    @Mock private EntityManager entityManager;

    private AttendanceStateFactory stateFactory;
    private RequestWithdrawalService withdrawalService;
    private RemoteCheckInController controller;

    private User employee;
    private User manager;
    private Shift mainShift;
    private Branch branch;

    @BeforeEach
    void setUp() {
        stateFactory = new AttendanceStateFactory(attendanceService, attendanceRepository, scheduleRepository);
        withdrawalService = new RequestWithdrawalService(
                employeeRequestRepository,
                attendanceRepository,
                attendanceLogRepository,
                userRepository,
                approvalDecisionRepository,
                auditLogService,
                requestGate,
                lateRequestIntakeService,
                entityManager
        );
        ReflectionTestUtils.setField(withdrawalService, "attendanceService", attendanceService);

        controller = new RemoteCheckInController(
                attendanceRepository,
                attendanceService,
                authenticatedUserService,
                messagingTemplate,
                auditLogRepository,
                emailService,
                dataScopeService,
                stateFactory,
                requestGate,
                withdrawalService,
                entityManager
        );

        branch = Branch.builder().id(1L).branchName("Trụ sở chính").build();
        Department hrDept = Department.builder().id(3L).departmentName("Phòng Nhân sự").branch(branch).build();
        Department execDept = Department.builder().id(1L).departmentName("Ban Giám đốc").branch(branch).build();
        employee = User.builder()
                .id(100L)
                .email("emp@demo.local")
                .fullName("Nguyễn Văn Nhân Viên")
                .branch(branch)
                .departmentEntity(hrDept)
                .build();
        manager = User.builder()
                .id(2L)
                .email("ceo@demo.local")
                .fullName("Nguyễn Minh Anh")
                .branch(branch)
                .departmentEntity(execDept)
                .build();
        mainShift = Shift.builder()
                .id(5L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakDurationMinutes(60)
                .build();
    }

    // 1. State Machine: PENDING_REMOTE chưa check-out -> REMOTE_PENDING, cho phép remote checkout
    @Test
    void stateFactory_pendingRemoteWithoutCheckOut_resolvesRemotePendingAndAllowsRemoteCheckoutOnly() {
        Attendance att = Attendance.builder()
                .id(1L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(2)))
                .status(AttendanceStatus.PENDING_REMOTE)
                .build();

        AttendanceState state = stateFactory.resolveState(att);
        assertEquals(AttendanceLifecycleState.REMOTE_PENDING, state.getLifecycleState());
        assertFalse(state.canCheckIn());
        assertFalse(state.canCheckOut());
        assertFalse(state.canSubmitRemote());
        assertTrue(state.canSubmitRemoteCheckOut());
    }

    // 2. State Machine: PENDING_REMOTE đã check-out -> REMOTE_PENDING_COMPLETED
    @Test
    void stateFactory_pendingRemoteWithCheckOut_resolvesRemotePendingCompleted() {
        Attendance att = Attendance.builder()
                .id(2L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(8)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.now()))
                .status(AttendanceStatus.PENDING_REMOTE)
                .build();

        AttendanceState state = stateFactory.resolveState(att);
        assertEquals(AttendanceLifecycleState.REMOTE_PENDING_COMPLETED, state.getLifecycleState());
        assertFalse(state.canCheckIn());
        assertFalse(state.canCheckOut());
        assertFalse(state.canSubmitRemote());
        assertFalse(state.canSubmitRemoteCheckOut());
    }

    // 3. State Machine: PENDING_REMOTE_CHECKOUT -> REMOTE_CHECKOUT_PENDING
    @Test
    void stateFactory_pendingRemoteCheckout_resolvesRemoteCheckoutPending() {
        Attendance att = Attendance.builder()
                .id(3L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(8)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.now()))
                .status(AttendanceStatus.PENDING_REMOTE_CHECKOUT)
                .build();

        AttendanceState state = stateFactory.resolveState(att);
        assertEquals(AttendanceLifecycleState.REMOTE_CHECKOUT_PENDING, state.getLifecycleState());
        assertFalse(state.canCheckIn());
        assertFalse(state.canCheckOut());
        assertFalse(state.canSubmitRemoteCheckOut());
    }

    // 4. State Machine: IN_SHIFT cho phép cả check-out VP lẫn check-out từ xa
    @Test
    void stateFactory_inShift_allowsBothOfficeAndRemoteCheckout() {
        Attendance att = Attendance.builder()
                .id(4L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(3)))
                .status(AttendanceStatus.ON_TIME)
                .build();

        AttendanceState state = stateFactory.resolveState(att);
        assertEquals(AttendanceLifecycleState.IN_SHIFT, state.getLifecycleState());
        assertTrue(state.canCheckOut());
        assertTrue(state.canSubmitRemoteCheckOut());
        assertFalse(state.canSubmitRemote());
    }

    // 5. State Machine: REMOTE chưa ra ca vs đã ra ca
    @Test
    void stateFactory_remoteInShift_vs_remoteCompleted() {
        Attendance inShift = Attendance.builder()
                .id(5L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(4)))
                .status(AttendanceStatus.REMOTE)
                .build();
        AttendanceState activeState = stateFactory.resolveState(inShift);
        assertEquals(AttendanceLifecycleState.REMOTE_IN_SHIFT, activeState.getLifecycleState());
        assertTrue(activeState.canSubmitRemoteCheckOut());

        inShift.setCheckOutTime(Timestamp.valueOf(LocalDateTime.now()));
        AttendanceState completedState = stateFactory.resolveState(inShift);
        assertEquals(AttendanceLifecycleState.SHIFT_COMPLETED, completedState.getLifecycleState());
        assertFalse(completedState.canSubmitRemoteCheckOut());
    }

    // 6. Parser: AttendanceStatus.fromString phân biệt chuẩn PENDING_REMOTE_CHECKOUT / PENDING_REMOTE / REMOTE
    @Test
    void attendanceStatusFromString_parsesPendingRemoteCheckoutBeforeRemote() {
        assertEquals(AttendanceStatus.PENDING_REMOTE_CHECKOUT, AttendanceStatus.fromString("PENDING_REMOTE_CHECKOUT"));
        assertEquals(AttendanceStatus.PENDING_REMOTE_CHECKOUT, AttendanceStatus.fromString("CHỜ DUYỆT RA CA TỪ XA"));
        assertEquals(AttendanceStatus.PENDING_REMOTE, AttendanceStatus.fromString("PENDING_REMOTE"));
        assertEquals(AttendanceStatus.PENDING_REMOTE, AttendanceStatus.fromString("CHỜ DUYỆT TỪ XA"));
        assertEquals(AttendanceStatus.REMOTE, AttendanceStatus.fromString("LÀM TỪ XA"));
    }

    // 7. Remote Check-out khi đang REMOTE_IN_SHIFT (đã duyệt từ xa) -> hoàn tất ca luôn
    @Test
    void remoteCheckOut_fromRemoteInShift_completesShiftImmediately() {
        Attendance att = Attendance.builder()
                .id(10L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(9)))
                .status(AttendanceStatus.REMOTE)
                .note("Làm tại nhà")
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(attendanceRepository.findActiveCheckInForCheckOut(employee.getId())).thenReturn(Optional.of(att));
        when(attendanceRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(att));
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eq(mainShift), eq(employee), any())).thenReturn(480);
        when(attendanceService.calculateApprovedOvertimeMinutes(eq(mainShift), eq(employee), any(), any(), any())).thenReturn(0);
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        var resp = controller.remoteCheckOut(new RemoteCheckInRequest(null, null));

        assertTrue(resp.isSuccess());
        assertEquals(AttendanceStatus.REMOTE, att.getStatus());
        assertNotNull(att.getCheckOutTime());
        assertEquals(480, att.getWorkedMinutes());
        verify(attendanceService).recordLog(eq(10L), eq(AttendanceLogEventType.CHECK_OUT), any(), eq(AttendanceVerifyMethod.REMOTE), eq(1L), isNull(), isNull(), isNull(), isNull());
        verify(auditLogRepository).save(any(AuditLog.class));
        assertEquals(AttendanceLifecycleState.SHIFT_COMPLETED, stateFactory.resolveState(att).getLifecycleState());
    }

    // 8. Remote Check-out khi đang PENDING_REMOTE (sếp chưa kịp duyệt) -> giữ PENDING_REMOTE + bảo toàn giờ ra ca
    @Test
    void remoteCheckOut_fromPendingRemote_preservesCheckOutAndKeepsPendingRemote() {
        Attendance att = Attendance.builder()
                .id(11L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(9)))
                .status(AttendanceStatus.PENDING_REMOTE)
                .note("Lý do từ xa: Công tác khách hàng")
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(attendanceRepository.findActiveCheckInForCheckOut(employee.getId())).thenReturn(Optional.empty());
        when(attendanceRepository.findPendingRemoteCheckInForCheckOut(employee.getId())).thenReturn(Optional.of(att));
        when(attendanceRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(att));
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eq(mainShift), eq(employee), any())).thenReturn(480);
        when(attendanceService.calculateApprovedOvertimeMinutes(eq(mainShift), eq(employee), any(), any(), any())).thenReturn(0);
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        var resp = controller.remoteCheckOut(new RemoteCheckInRequest(null, "Hoàn tất làm việc chiều"));

        assertTrue(resp.isSuccess());
        assertEquals(AttendanceStatus.PENDING_REMOTE, att.getStatus());
        assertNotNull(att.getCheckOutTime());
        assertEquals(480, att.getWorkedMinutes());
        assertEquals(AttendanceLifecycleState.REMOTE_PENDING_COMPLETED, stateFactory.resolveState(att).getLifecycleState());
    }

    // 9. Remote Check-out khi đang IN_SHIFT tại VP mà bỏ trống lý do -> VALIDATION_FAILED
    @Test
    void remoteCheckOut_fromOfficeInShift_requiresReason() {
        Attendance att = Attendance.builder()
                .id(12L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(Timestamp.valueOf(LocalDateTime.now().minusHours(5)))
                .status(AttendanceStatus.ON_TIME)
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(attendanceRepository.findActiveCheckInForCheckOut(employee.getId())).thenReturn(Optional.of(att));
        when(attendanceRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(att));

        AppException ex = assertThrows(AppException.class,
                () -> controller.remoteCheckOut(new RemoteCheckInRequest(null, "   ")));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        verify(attendanceRepository, never()).save(any());
    }

    // 10. Remote Check-out khi đang IN_SHIFT tại VP -> PENDING_REMOTE_CHECKOUT, giữ nguyên checkInTime sáng
    @Test
    void remoteCheckOut_fromOfficeInShift_transitionsToPendingRemoteCheckout() {
        Timestamp morningCheckIn = Timestamp.valueOf(LocalDateTime.now().minusHours(8));
        Attendance att = Attendance.builder()
                .id(13L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .checkInTime(morningCheckIn)
                .status(AttendanceStatus.ON_TIME)
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(attendanceRepository.findActiveCheckInForCheckOut(employee.getId())).thenReturn(Optional.of(att));
        when(attendanceRepository.findByIdForUpdate(13L)).thenReturn(Optional.of(att));
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eq(mainShift), eq(employee), any())).thenReturn(450);
        when(attendanceService.calculateApprovedOvertimeMinutes(eq(mainShift), eq(employee), any(), any(), any())).thenReturn(0);
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        // Bắt đầu transaction sync giả lập để afterCommit không báo inactive synchronization
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            var resp = controller.remoteCheckOut(new RemoteCheckInRequest(null, "Gặp khách hàng ngoài văn phòng"));
            assertTrue(resp.isSuccess());
            assertEquals(AttendanceStatus.PENDING_REMOTE_CHECKOUT, att.getStatus());
            assertEquals(morningCheckIn, att.getCheckInTime());
            assertNotNull(att.getCheckOutTime());
            assertEquals(450, att.getWorkedMinutes());
            assertTrue(att.getNote().contains("[Check-out từ xa]"));
            assertEquals(AttendanceLifecycleState.REMOTE_CHECKOUT_PENDING, stateFactory.resolveState(att).getLifecycleState());
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
    }

    // 11. Remote Check-out bị chặn khi chưa vào ca (AWAITING_CHECK_IN)
    @Test
    void remoteCheckOut_rejectsWhenAwaitingCheckIn() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        when(attendanceRepository.findActiveCheckInForCheckOut(employee.getId())).thenReturn(Optional.empty());
        when(attendanceRepository.findPendingRemoteCheckInForCheckOut(employee.getId())).thenReturn(Optional.empty());
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(employee.getId()), any())).thenReturn(List.of());
        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(employee.getId()), any())).thenReturn(List.of());
        when(attendanceService.findApprovedOvertimeShifts(eq(employee), any())).thenReturn(List.of());

        AppException ex = assertThrows(AppException.class,
                () -> controller.remoteCheckOut(new RemoteCheckInRequest(null, "Ra ca từ xa")));
        assertEquals(ErrorCode.INVALID_ATTENDANCE_STATE, ex.getErrorCode());
    }

    // 12. Mốc 3: Duyệt PENDING_REMOTE đã ra ca sang ngày hôm sau -> REMOTE với đầy đủ workedMinutes
    @Test
    void approveRemote_pendingRemoteCompleted_approvesWithFullWorkedMinutes() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        Attendance att = Attendance.builder()
                .id(20L).user(employee).shift(mainShift)
                .date(Date.valueOf(yesterday))
                .checkInTime(Timestamp.valueOf(yesterday.atTime(8, 0)))
                .checkOutTime(Timestamp.valueOf(yesterday.atTime(17, 0)))
                .status(AttendanceStatus.PENDING_REMOTE)
                .note("Lý do từ xa: WFH")
                .build();

        when(attendanceRepository.findById(20L)).thenReturn(Optional.of(att));
        when(authenticatedUserService.getCurrentUser()).thenReturn(manager);
        when(dataScopeService.canAccessUser(employee.getId(), "attendance:approve_remote")).thenReturn(true);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eq(mainShift), eq(employee), any())).thenReturn(480);
        when(attendanceService.calculateApprovedOvertimeMinutes(eq(mainShift), eq(employee), any(), any(), any())).thenReturn(0);
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        var resp = controller.approveRemoteCheckIn(20L, "APPROVE");

        assertTrue(resp.isSuccess());
        assertEquals(AttendanceStatus.REMOTE, att.getStatus());
        assertEquals(480, att.getWorkedMinutes());
        assertNotNull(att.getCheckInTime());
        assertNotNull(att.getCheckOutTime());
        assertEquals(AttendanceLifecycleState.SHIFT_COMPLETED, stateFactory.resolveState(att).getLifecycleState());
    }

    // 13. Mốc 2: Từ chối PENDING_REMOTE trong ngày (chưa ra ca) -> REJECTED cho phép check-in lại tại VP
    @Test
    void approveRemote_rejectPendingRemoteInSameDayWithoutCheckOut_setsRejected() {
        LocalDate today = LocalDate.now();
        Attendance att = Attendance.builder()
                .id(21L).user(employee).shift(mainShift)
                .date(Date.valueOf(today))
                .checkInTime(Timestamp.valueOf(today.atTime(8, 10)))
                .checkOutTime(null)
                .status(AttendanceStatus.PENDING_REMOTE)
                .note("Lý do từ xa: Kẹt xe")
                .build();

        when(attendanceRepository.findById(21L)).thenReturn(Optional.of(att));
        when(authenticatedUserService.getCurrentUser()).thenReturn(manager);
        when(dataScopeService.canAccessUser(employee.getId(), "attendance:approve_remote")).thenReturn(true);
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        controller.approveRemoteCheckIn(21L, "REJECT");

        assertEquals(AttendanceStatus.REJECTED, att.getStatus());
        assertNull(att.getCheckInTime());
        assertNull(att.getCheckOutTime());
        assertEquals(AttendanceLifecycleState.AWAITING_CHECK_IN, stateFactory.resolveState(att).getLifecycleState());
    }

    // 14. Mốc 3: Từ chối PENDING_REMOTE đã qua ngày (hoặc đã ra ca) -> chốt thẳng ABSENT, không kẹt khóa công
    @Test
    void approveRemote_rejectPendingRemoteAfterDay_setsAbsentToAvoidTimesheetDeadlock() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        Attendance att = Attendance.builder()
                .id(22L).user(employee).shift(mainShift)
                .date(Date.valueOf(yesterday))
                .checkInTime(Timestamp.valueOf(yesterday.atTime(8, 0)))
                .checkOutTime(Timestamp.valueOf(yesterday.atTime(17, 0)))
                .status(AttendanceStatus.PENDING_REMOTE)
                .note("Lý do từ xa: Việc cá nhân")
                .build();

        when(attendanceRepository.findById(22L)).thenReturn(Optional.of(att));
        when(authenticatedUserService.getCurrentUser()).thenReturn(manager);
        when(dataScopeService.canAccessUser(employee.getId(), "attendance:approve_remote")).thenReturn(true);
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        controller.approveRemoteCheckIn(22L, "REJECT");

        assertEquals(AttendanceStatus.ABSENT, att.getStatus());
        assertNull(att.getCheckInTime());
        assertNull(att.getCheckOutTime());
        assertEquals(0, att.getWorkedMinutes());
    }

    // 15. Duyệt PENDING_REMOTE_CHECKOUT (sáng đi muộn + chiều ra sớm) -> tính chuẩn LATE_AND_EARLY_LEAVE
    @Test
    void approveRemote_approvePendingRemoteCheckout_restoresLateAndAppliesEarlyLeave() {
        LocalDate today = LocalDate.now();
        Attendance att = Attendance.builder()
                .id(23L).user(employee).shift(mainShift)
                .date(Date.valueOf(today))
                .checkInTime(Timestamp.valueOf(today.atTime(8, 30)))
                .checkOutTime(Timestamp.valueOf(today.atTime(16, 0)))
                .status(AttendanceStatus.PENDING_REMOTE_CHECKOUT)
                .note("[Check-out từ xa] Gặp khách hàng")
                .build();

        when(attendanceRepository.findById(23L)).thenReturn(Optional.of(att));
        when(authenticatedUserService.getCurrentUser()).thenReturn(manager);
        when(dataScopeService.canAccessUser(employee.getId(), "attendance:approve_remote")).thenReturn(true);
        when(attendanceService.evaluateScheduledShiftCheckInStatus(eq(mainShift), any())).thenReturn(AttendanceStatus.LATE);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eq(mainShift), eq(employee), any())).thenReturn(390);
        when(attendanceService.calculateApprovedOvertimeMinutes(eq(mainShift), eq(employee), any(), any(), any())).thenReturn(0);
        doAnswer(inv -> {
            Attendance a = inv.getArgument(0);
            a.setStatus(AttendanceStatus.LATE_AND_EARLY_LEAVE);
            return null;
        }).when(attendanceService).calculateAndSetCheckOutStatus(eq(att), eq(employee), any(), any());
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        controller.approveRemoteCheckIn(23L, "APPROVE");

        assertEquals(AttendanceStatus.LATE_AND_EARLY_LEAVE, att.getStatus());
        assertEquals(390, att.getWorkedMinutes());
        assertNotNull(att.getCheckInTime());
        assertNotNull(att.getCheckOutTime());
    }

    // 16. Từ chối PENDING_REMOTE_CHECKOUT trong ngày vs qua ngày -> luôn bảo toàn checkInTime buổi sáng
    @Test
    void approveRemote_rejectPendingRemoteCheckout_preservesMorningCheckIn() {
        LocalDate today = LocalDate.now();
        Timestamp morningIn = Timestamp.valueOf(today.atTime(8, 20));
        Attendance sameDayAtt = Attendance.builder()
                .id(24L).user(employee).shift(mainShift)
                .date(Date.valueOf(today))
                .checkInTime(morningIn)
                .checkOutTime(Timestamp.valueOf(today.atTime(16, 30)))
                .status(AttendanceStatus.PENDING_REMOTE_CHECKOUT)
                .build();

        when(attendanceRepository.findById(24L)).thenReturn(Optional.of(sameDayAtt));
        when(authenticatedUserService.getCurrentUser()).thenReturn(manager);
        when(dataScopeService.canAccessUser(employee.getId(), "attendance:approve_remote")).thenReturn(true);
        when(attendanceService.evaluateScheduledShiftCheckInStatus(eq(mainShift), any())).thenReturn(AttendanceStatus.LATE);
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        controller.approveRemoteCheckIn(24L, "REJECT");

        assertEquals(AttendanceStatus.LATE, sameDayAtt.getStatus());
        assertEquals(morningIn, sameDayAtt.getCheckInTime());
        assertNull(sameDayAtt.getCheckOutTime());
        assertEquals(AttendanceLifecycleState.IN_SHIFT, stateFactory.resolveState(sameDayAtt).getLifecycleState());

        // Trường hợp đã qua ngày -> chuyển FORGOT_CHECKOUT nhưng vẫn giữ checkInTime sáng
        LocalDate yesterday = LocalDate.now().minusDays(1);
        Timestamp yesterdayIn = Timestamp.valueOf(yesterday.atTime(8, 0));
        Attendance pastDayAtt = Attendance.builder()
                .id(25L).user(employee).shift(mainShift)
                .date(Date.valueOf(yesterday))
                .checkInTime(yesterdayIn)
                .checkOutTime(Timestamp.valueOf(yesterday.atTime(17, 0)))
                .status(AttendanceStatus.PENDING_REMOTE_CHECKOUT)
                .build();

        when(attendanceRepository.findById(25L)).thenReturn(Optional.of(pastDayAtt));
        when(attendanceService.evaluateScheduledShiftCheckInStatus(eq(mainShift), any())).thenReturn(AttendanceStatus.ON_TIME);

        controller.approveRemoteCheckIn(25L, "REJECT");

        assertEquals(AttendanceStatus.FORGOT_CHECKOUT, pastDayAtt.getStatus());
        assertEquals(yesterdayIn, pastDayAtt.getCheckInTime());
        assertNull(pastDayAtt.getCheckOutTime());
    }

    // 17. Chặn tự duyệt (SoD) và chặn duyệt ngoài phạm vi DataScope
    @Test
    void approveRemote_blocksSelfApproval_and_outOfScopeApprover() {
        Attendance selfAtt = Attendance.builder()
                .id(26L).user(manager).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .status(AttendanceStatus.PENDING_REMOTE)
                .build();

        when(attendanceRepository.findById(26L)).thenReturn(Optional.of(selfAtt));
        when(authenticatedUserService.getCurrentUser()).thenReturn(manager);
        when(dataScopeService.canAccessUser(manager.getId(), "attendance:approve_remote")).thenReturn(true);

        AppException selfEx = assertThrows(AppException.class,
                () -> controller.approveRemoteCheckIn(26L, "APPROVE"));
        assertEquals(ErrorCode.AUTH_FORBIDDEN, selfEx.getErrorCode());

        Attendance otherAtt = Attendance.builder()
                .id(27L).user(employee).shift(mainShift)
                .date(Date.valueOf(LocalDate.now()))
                .status(AttendanceStatus.PENDING_REMOTE_CHECKOUT)
                .build();
        when(attendanceRepository.findById(27L)).thenReturn(Optional.of(otherAtt));
        when(dataScopeService.canAccessUser(employee.getId(), "attendance:approve_remote")).thenReturn(false);

        AppException scopeEx = assertThrows(AppException.class,
                () -> controller.approveRemoteCheckIn(27L, "APPROVE"));
        assertEquals(ErrorCode.AUTH_FORBIDDEN, scopeEx.getErrorCode());
    }

    // 18. Nhân viên tự thu hồi PENDING_REMOTE_CHECKOUT -> giữ nguyên checkInTime sáng & khôi phục đúng LATE
    @Test
    void cancelRemoteCheckout_preservesMorningCheckInAndRestoresLateStatus() {
        LocalDate today = LocalDate.now();
        Timestamp morningIn = Timestamp.valueOf(today.atTime(8, 25));
        Attendance att = Attendance.builder()
                .id(28L).user(employee).shift(mainShift)
                .date(Date.valueOf(today))
                .checkInTime(morningIn)
                .checkOutTime(Timestamp.valueOf(today.atTime(16, 45)))
                .workedMinutes(440)
                .status(AttendanceStatus.PENDING_REMOTE_CHECKOUT)
                .build();

        when(attendanceRepository.findByIdForUpdate(28L)).thenReturn(Optional.of(att));
        when(attendanceService.evaluateScheduledShiftCheckInStatus(eq(mainShift), any())).thenReturn(AttendanceStatus.LATE);

        withdrawalService.cancelRemoteCheckIn(28L, employee, "Quay lại văn phòng kịp giờ");

        assertEquals(AttendanceStatus.LATE, att.getStatus());
        assertEquals(morningIn, att.getCheckInTime());
        assertNull(att.getCheckOutTime());
        assertNull(att.getWorkedMinutes());
        verify(attendanceRepository, never()).delete(any());
        verify(attendanceRepository).save(att);
        verify(auditLogService).record(eq("CANCEL_REMOTE_CHECKOUT"), eq("Attendance"), eq(28L), eq(employee), anyString(), contains("LATE"));
    }
}
