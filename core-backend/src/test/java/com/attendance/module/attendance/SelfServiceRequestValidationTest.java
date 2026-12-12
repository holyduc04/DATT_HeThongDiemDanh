package com.attendance.module.attendance;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.exception.AppException;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.controller.CorrectionController;
import com.attendance.module.attendance.controller.RemoteCheckInController;
import com.attendance.module.attendance.dto.RemoteCheckInRequest;
import com.attendance.module.attendance.dto.SubmitAttendanceCorrectionRequest;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.attendance.statemachine.AttendanceContext;
import com.attendance.module.attendance.statemachine.AttendanceState;
import com.attendance.module.attendance.statemachine.AttendanceStateFactory;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.controller.LeaveController;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.RequestWithdrawalService;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.leave.service.LeaveAttendanceEffectService;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.schedule.controller.ShiftChangeRequestController;
import com.attendance.module.schedule.dto.SubmitShiftChangeRequest;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.schedule.service.DepartmentScheduleService;
import com.attendance.module.system.model.AuditLog;
import com.attendance.module.system.repository.AuditLogRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.system.service.IdempotencyService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class SelfServiceRequestValidationTest {

    private User currentUser;
    private Branch defaultBranch;

    @BeforeEach
    void setUpCommon() {
        Department department = Department.builder().id(2L).departmentName("Phòng Kỹ thuật").build();
        defaultBranch = Branch.builder().id(1L).branchName("Trụ sở chính").build();
        currentUser = User.builder()
                .id(10L)
                .email("user10@company.com")
                .fullName("Nguyen Van A")
                .departmentEntity(department)
                .branch(defaultBranch)
                .build();
    }

    // =========================================================================
    // 1. CORRECTION TESTS
    // =========================================================================
    @Nested
    @DisplayName("CorrectionController - Validation & Business Invariants")
    class CorrectionValidationTests {

        @Mock private EmployeeRequestRepository employeeRequestRepository;
        @Mock private AttendanceRepository attendanceRepository;
        @Mock private AuditLogRepository auditLogRepository;
        @Mock private ApprovalDecisionRepository approvalDecisionRepository;
        @Mock private AuthenticatedUserService authenticatedUserService;
        @Mock private AttendanceService attendanceService;
        @Mock private DataScopeService dataScopeService;
        @Mock private TimesheetRequestGateService requestGate;
        @Mock private LateRequestIntakeService lateRequestIntakeService;
        @Mock private EntityManager entityManager;

        private CorrectionController correctionController;

        @BeforeEach
        void setUp() {
            correctionController = new CorrectionController(
                    employeeRequestRepository,
                    attendanceRepository,
                    auditLogRepository,
                    approvalDecisionRepository,
                    authenticatedUserService,
                    attendanceService,
                    dataScopeService,
                    requestGate,
                    lateRequestIntakeService,
                    mock(RequestWithdrawalService.class),
                    entityManager
            );
            when(authenticatedUserService.getCurrentUser()).thenReturn(currentUser);
        }

        @Test
        @DisplayName("Correction: Reject lý do rỗng hoặc chỉ toàn khoảng trắng")
        void submitCorrection_BlankReason_ThrowsValidationFailed() {
            SubmitAttendanceCorrectionRequest requestNull = new SubmitAttendanceCorrectionRequest(
                    1L, "2026-11-04 08:00:00", "2026-11-04 17:00:00", null, null);
            SubmitAttendanceCorrectionRequest requestEmpty = new SubmitAttendanceCorrectionRequest(
                    1L, "2026-11-04 08:00:00", "2026-11-04 17:00:00", "   ", null);

            assertThatThrownBy(() -> correctionController.submitCorrection(requestNull))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        assertThat(appEx.getMessage()).contains("Cần nêu lý do giải trình chấm công");
                    });

            assertThatThrownBy(() -> correctionController.submitCorrection(requestEmpty))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    });
        }

        @Test
        @DisplayName("Correction: Reject lý do quá dài (> 500 ký tự)")
        void submitCorrection_ReasonExceeds500Chars_ThrowsValidationFailed() {
            String longReason = "A".repeat(501);
            SubmitAttendanceCorrectionRequest request = new SubmitAttendanceCorrectionRequest(
                    1L, "2026-11-04 08:00:00", "2026-11-04 17:00:00", longReason, null);

            assertThatThrownBy(() -> correctionController.submitCorrection(request))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        assertThat(appEx.getMessage()).contains("tối đa 500 ký tự");
                    });
        }

        @Test
        @DisplayName("Correction: Reject duplicate pending và sử dụng findByIdForUpdate khóa bi quan")
        void submitCorrection_DuplicatePending_ThrowsValidationFailedAndUsesPessimisticLock() {
            Long attendanceId = 100L;
            Attendance att = Attendance.builder()
                    .id(attendanceId)
                    .user(currentUser)
                    .date(Date.valueOf("2026-11-04"))
                    .checkInTime(Timestamp.valueOf("2026-11-04 08:30:00"))
                    .build();

            when(attendanceRepository.findByIdForUpdate(attendanceId)).thenReturn(Optional.of(att));
            when(employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                    EmployeeRequestType.ATTENDANCE_CORRECTION, attendanceId, ApprovalStatus.PENDING)).thenReturn(true);

            SubmitAttendanceCorrectionRequest request = new SubmitAttendanceCorrectionRequest(
                    attendanceId, "2026-11-04 08:00:00", "2026-11-04 17:00:00", "Quên quẹt thẻ", null);

            assertThatThrownBy(() -> correctionController.submitCorrection(request))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        assertThat(appEx.getMessage()).contains("đã có một giải trình đang chờ xử lý");
                    });

            verify(attendanceRepository, times(1)).findByIdForUpdate(attendanceId);
            verify(employeeRequestRepository, never()).save(any());
        }

        @Test
        @DisplayName("Correction: Reject no-op request (không thay đổi giờ vào lẫn giờ ra)")
        void submitCorrection_NoOpChange_ThrowsValidationFailed() {
            Long attendanceId = 101L;
            Timestamp existingIn = Timestamp.valueOf("2026-11-04 08:00:00");
            Timestamp existingOut = Timestamp.valueOf("2026-11-04 17:00:00");
            Attendance att = Attendance.builder()
                    .id(attendanceId)
                    .user(currentUser)
                    .date(Date.valueOf("2026-11-04"))
                    .checkInTime(existingIn)
                    .checkOutTime(existingOut)
                    .build();

            when(attendanceRepository.findByIdForUpdate(attendanceId)).thenReturn(Optional.of(att));
            when(employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                    EmployeeRequestType.ATTENDANCE_CORRECTION, attendanceId, ApprovalStatus.PENDING)).thenReturn(false);

            SubmitAttendanceCorrectionRequest request = new SubmitAttendanceCorrectionRequest(
                    attendanceId, "2026-11-04 08:00:00", "2026-11-04 17:00:00", "Muốn xin lại", null);

            assertThatThrownBy(() -> correctionController.submitCorrection(request))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        assertThat(appEx.getMessage()).contains("Giải trình phải thay đổi ít nhất giờ vào hoặc giờ ra");
                    });
        }

        @Test
        @DisplayName("Correction: Chấp nhận check-out ngày hôm sau cho ca làm việc qua đêm (overnight shift)")
        void submitCorrection_OvernightShift_NextDayCheckout_Success() {
            Long attendanceId = 102L;
            Shift overnightShift = Shift.builder()
                    .id(50L)
                    .shiftName("Ca đêm")
                    .startTime(LocalTime.of(22, 0))
                    .endTime(LocalTime.of(6, 0)) // Ca qua đêm: endTime < startTime
                    .build();

            Attendance att = Attendance.builder()
                    .id(attendanceId)
                    .user(currentUser)
                    .shift(overnightShift)
                    .date(Date.valueOf("2026-11-04"))
                    .checkInTime(Timestamp.valueOf("2026-11-04 22:00:00"))
                    .checkOutTime(null)
                    .build();

            when(attendanceRepository.findByIdForUpdate(attendanceId)).thenReturn(Optional.of(att));
            when(employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                    EmployeeRequestType.ATTENDANCE_CORRECTION, attendanceId, ApprovalStatus.PENDING)).thenReturn(false);
            when(employeeRequestRepository.save(any(EmployeeRequest.class))).thenAnswer(i -> i.getArgument(0));

            SubmitAttendanceCorrectionRequest request = new SubmitAttendanceCorrectionRequest(
                    attendanceId, "2026-11-04 22:00:00", "2026-11-05 06:00:00", "Quên bấm check-out ca đêm", null);

            var response = correctionController.submitCorrection(request);

            assertThat(response).isNotNull();
            assertThat(response.isSuccess()).isTrue();
            verify(requestGate, times(1)).assertOpenForRequest(
                    LocalDate.of(2026, 11, 4), LocalDate.of(2026, 11, 4), currentUser.getDepartmentId());
            ArgumentCaptor<EmployeeRequest> captor = ArgumentCaptor.forClass(EmployeeRequest.class);
            verify(employeeRequestRepository).save(captor.capture());
            EmployeeRequest saved = captor.getValue();
            assertThat(EmployeeRequestPayload.parseCorrection(saved.getPayloadJson()).requestedCheckOutTimestamp())
                    .isEqualTo(Timestamp.valueOf("2026-11-05 06:00:00"));
        }

        @Test
        @DisplayName("Correction: Ca ngày bình thường nếu check-out sang ngày hôm sau bị reject VAL_INVALID_INPUT")
        void submitCorrection_DayShift_NextDayCheckout_ThrowsInvalidInput() {
            Long attendanceId = 103L;
            Shift dayShift = Shift.builder()
                    .id(51L)
                    .shiftName("Ca sáng")
                    .startTime(LocalTime.of(8, 0))
                    .endTime(LocalTime.of(17, 0))
                    .build();

            Attendance att = Attendance.builder()
                    .id(attendanceId)
                    .user(currentUser)
                    .shift(dayShift)
                    .date(Date.valueOf("2026-11-04"))
                    .checkInTime(Timestamp.valueOf("2026-11-04 08:00:00"))
                    .checkOutTime(null)
                    .build();

            when(attendanceRepository.findByIdForUpdate(attendanceId)).thenReturn(Optional.of(att));
            when(employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                    EmployeeRequestType.ATTENDANCE_CORRECTION, attendanceId, ApprovalStatus.PENDING)).thenReturn(false);

            SubmitAttendanceCorrectionRequest request = new SubmitAttendanceCorrectionRequest(
                    attendanceId, "2026-11-04 08:00:00", "2026-11-05 17:00:00", "Nhầm lẫn ngày ra", null);

            assertThatThrownBy(() -> correctionController.submitCorrection(request))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VAL_INVALID_INPUT);
                        assertThat(appEx.getMessage()).contains("Ngày Check-out yêu cầu sửa phải trùng với ngày của bản ghi gốc!");
                    });
        }
    }

    // =========================================================================
    // 2. REMOTE CHECK-IN TESTS
    // =========================================================================
    @Nested
    @DisplayName("RemoteCheckInController - Validation, Resubmission & Audit Invariants")
    class RemoteCheckInValidationTests {

        @Mock private AttendanceRepository attendanceRepository;
        @Mock private AttendanceService attendanceService;
        @Mock private AuthenticatedUserService authenticatedUserService;
        @Mock private SimpMessagingTemplate messagingTemplate;
        @Mock private AuditLogRepository auditLogRepository;
        @Mock private EmailService emailService;
        @Mock private DataScopeService dataScopeService;
        @Mock private AttendanceStateFactory attendanceStateFactory;
        @Mock private TimesheetRequestGateService requestGate;
        @Mock private EntityManager entityManager;

        private RemoteCheckInController remoteCheckInController;

        @BeforeEach
        void setUp() {
            remoteCheckInController = new RemoteCheckInController(
                    attendanceRepository,
                    attendanceService,
                    authenticatedUserService,
                    messagingTemplate,
                    auditLogRepository,
                    emailService,
                    dataScopeService,
                    attendanceStateFactory,
                    requestGate,
                    mock(RequestWithdrawalService.class),
                    entityManager
            );
            when(authenticatedUserService.getCurrentUser()).thenReturn(currentUser);
            TransactionSynchronizationManager.initSynchronization();
        }

        @AfterEach
        void tearDown() {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }

        private void mockValidRemoteState() {
            AttendanceContext context = mock(AttendanceContext.class);
            AttendanceState state = mock(AttendanceState.class);
            when(attendanceStateFactory.createContextForUser(currentUser)).thenReturn(context);
            when(context.getCurrentState()).thenReturn(state);
            when(state.canSubmitRemote()).thenReturn(true);
        }

        @Test
        @DisplayName("Remote Check-in: Reject lý do rỗng hoặc quá 350 ký tự")
        void remoteCheckIn_BlankOrExcessiveReason_ThrowsValidationFailed() {
            mockValidRemoteState();

            RemoteCheckInRequest reqEmpty = new RemoteCheckInRequest(1L, "   ");
            assertThatThrownBy(() -> remoteCheckInController.remoteCheckIn(reqEmpty))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        assertThat(appEx.getMessage()).contains("Cần nêu lý do điểm danh từ xa, tối đa 350 ký tự");
                    });

            RemoteCheckInRequest reqTooLong = new RemoteCheckInRequest(1L, "B".repeat(351));
            assertThatThrownBy(() -> remoteCheckInController.remoteCheckIn(reqTooLong))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    });
        }

        @Test
        @DisplayName("Remote Check-in: Chặn nộp trùng trong ngày nếu bản ghi cũ khác REJECTED")
        void remoteCheckIn_DuplicateNonRejected_ThrowsAlreadyCheckedIn() {
            mockValidRemoteState();

            Shift shift = Shift.builder().id(20L).shiftName("Hành chính").build();
            when(attendanceService.getScheduledShift(eq(currentUser), any(Date.class), eq(20L))).thenReturn(shift);

            Attendance existingPending = Attendance.builder()
                    .id(201L)
                    .user(currentUser)
                    .status(AttendanceStatus.PENDING_REMOTE)
                    .build();

            when(attendanceRepository.findByUserIdAndDateAndShiftIdForUpdate(eq(currentUser.getId()), any(Date.class), eq(shift.getId())))
                    .thenReturn(Optional.of(existingPending));

            RemoteCheckInRequest request = new RemoteCheckInRequest(20L, "Xin làm remote");

            assertThatThrownBy(() -> remoteCheckInController.remoteCheckIn(request))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.ATT_ALREADY_CHECKED_IN);
                        assertThat(appEx.getMessage()).contains("Bạn đã có bản ghi điểm danh hoặc yêu cầu đang chờ duyệt trong hôm nay!");
                    });
        }

        @Test
        @DisplayName("Remote Check-in: Cho phép nộp lại khi REJECTED và ghi audit log RESUBMIT_REMOTE_CHECKIN")
        void remoteCheckIn_ResubmitWhenRejected_SuccessAndAuditLogged() {
            mockValidRemoteState();

            Shift shift = Shift.builder().id(20L).shiftName("Hành chính").build();
            when(attendanceService.getScheduledShift(eq(currentUser), any(Date.class), eq(20L))).thenReturn(shift);

            Timestamp oldCheckIn = Timestamp.valueOf("2026-11-04 08:15:00");
            Attendance existingRejected = Attendance.builder()
                    .id(202L)
                    .user(currentUser)
                    .shift(shift)
                    .status(AttendanceStatus.REJECTED)
                    .checkInTime(oldCheckIn)
                    .note("Lý do cũ (Bị từ chối)")
                    .build();

            when(attendanceRepository.findByUserIdAndDateAndShiftIdForUpdate(eq(currentUser.getId()), any(Date.class), eq(shift.getId())))
                    .thenReturn(Optional.of(existingRejected));
            when(attendanceRepository.save(any(Attendance.class))).thenAnswer(i -> i.getArgument(0));

            RemoteCheckInRequest request = new RemoteCheckInRequest(20L, "Nộp lại kèm bổ sung bằng chứng làm từ xa");

            var response = remoteCheckInController.remoteCheckIn(request);

            assertThat(response).isNotNull();
            assertThat(response.isSuccess()).isTrue();
            assertThat(response.getMessage()).contains("Đã gửi lại yêu cầu làm từ xa");

            // Verify attendance update
            assertThat(existingRejected.getStatus()).isEqualTo(AttendanceStatus.PENDING_REMOTE);
            assertThat(existingRejected.getNote()).isEqualTo("Lý do từ xa: Nộp lại kèm bổ sung bằng chứng làm từ xa");
            assertThat(existingRejected.getCheckOutTime()).isNull();
            assertThat(existingRejected.getCheckInTime()).isNotNull();

            // Verify Audit Log
            ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
            verify(auditLogRepository).save(auditCaptor.capture());
            AuditLog auditLog = auditCaptor.getValue();
            assertThat(auditLog.getAction()).isEqualTo("RESUBMIT_REMOTE_CHECKIN");
            assertThat(auditLog.getEntityName()).isEqualTo("Attendance");
            assertThat(auditLog.getEntityId()).isEqualTo(202L);
            assertThat(auditLog.getPerformedBy()).isEqualTo(currentUser.getEmail());
            assertThat(auditLog.getOldValues()).contains("status=REJECTED");
            assertThat(auditLog.getNewValues()).contains("status=PENDING_REMOTE");
        }
    }

    // =========================================================================
    // 3. SHIFT CHANGE REQUEST TESTS
    // =========================================================================
    @Nested
    @DisplayName("ShiftChangeRequestController - Validation Invariants")
    class ShiftChangeValidationTests {

        @Mock private EmployeeRequestRepository employeeRequestRepository;
        @Mock private UserRepository userRepository;
        @Mock private ShiftRepository shiftRepository;
        @Mock private UserShiftScheduleRepository scheduleRepository;
        @Mock private ApprovalDecisionRepository approvalDecisionRepository;
        @Mock private AuditLogService auditLogService;
        @Mock private AuthenticatedUserService authenticatedUserService;
        @Mock private DataScopeService dataScopeService;
        @Mock private IdempotencyService idempotencyService;
        @Mock private DepartmentScheduleService departmentScheduleService;
        @Mock private TimesheetRequestGateService requestGate;
        @Mock private EntityManager entityManager;

        private ShiftChangeRequestController shiftChangeController;

        @BeforeEach
        void setUp() {
            shiftChangeController = new ShiftChangeRequestController(
                    employeeRequestRepository,
                    userRepository,
                    shiftRepository,
                    scheduleRepository,
                    approvalDecisionRepository,
                    auditLogService,
                    authenticatedUserService,
                    dataScopeService,
                    idempotencyService,
                    departmentScheduleService,
                    requestGate,
                    mock(RequestWithdrawalService.class),
                    entityManager
            );
            when(dataScopeService.currentTenantId()).thenReturn(1L);
            lenient().when(dataScopeService.canAccessUser(currentUser.getId(), "shift:swap_propose")).thenReturn(true);
            when(idempotencyService.generateFingerprint(any(), any(), any(), any(), any())).thenReturn("fp-key");
            when(idempotencyService.tryAcquire(any(), any())).thenReturn(IdempotencyService.AcquireResult.acquired());
        }

        @Test
        @DisplayName("Shift Change: Reject lý do rỗng hoặc chỉ có khoảng trắng")
        void submitShiftRequest_BlankReason_ThrowsValidationFailed() {
            SubmitShiftChangeRequest request = new SubmitShiftChangeRequest(
                    currentUser.getId(), "2026-11-05", 2L, 1L, null, "   ");

            assertThatThrownBy(() -> shiftChangeController.submitShiftRequest(null, request))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        assertThat(appEx.getMessage()).contains("Cần nêu lý do đổi ca, tối đa 500 ký tự");
                    });

            verify(idempotencyService).release(anyString());
        }

        @Test
        @DisplayName("Shift Change: Reject lý do quá 500 ký tự")
        void submitShiftRequest_ReasonExceeds500Chars_ThrowsValidationFailed() {
            SubmitShiftChangeRequest request = new SubmitShiftChangeRequest(
                    currentUser.getId(), "2026-11-05", 2L, 1L, null, "S".repeat(501));

            assertThatThrownBy(() -> shiftChangeController.submitShiftRequest(null, request))
                    .isInstanceOf(AppException.class)
                    .satisfies(e -> {
                        AppException appEx = (AppException) e;
                        assertThat(appEx.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        assertThat(appEx.getMessage()).contains("Cần nêu lý do đổi ca, tối đa 500 ký tự");
                    });

            verify(idempotencyService).release(anyString());
        }

        @Test
        @DisplayName("Shift Change: Chấp nhận lý do hợp lệ và lưu đơn thành công")
        void submitShiftRequest_ValidReason_Success() {
            Long userId = currentUser.getId();
            Date targetDate = Date.valueOf("2026-11-05");
            Long reqShiftId = 2L;
            Long curShiftId = 1L;

            when(dataScopeService.canAccessUser(userId, "shift:swap_propose")).thenReturn(true);
            when(userRepository.findByIdIn(List.of(userId))).thenReturn(List.of(currentUser));

            Shift currentShift = Shift.builder().id(curShiftId).shiftName("Ca 1").build();
            Shift requestedShift = Shift.builder().id(reqShiftId).shiftName("Ca 2").build();
            when(shiftRepository.findById(reqShiftId)).thenReturn(Optional.of(requestedShift));

            UserShiftSchedule schedule = UserShiftSchedule.builder()
                    .id(301L)
                    .user(currentUser)
                    .shift(currentShift)
                    .scheduleDate(targetDate)
                    .build();
            when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(userId, targetDate))
                    .thenReturn(List.of(schedule));

            when(employeeRequestRepository.save(any(EmployeeRequest.class))).thenAnswer(i -> {
                EmployeeRequest r = i.getArgument(0);
                r.setId(401L);
                return r;
            });

            SubmitShiftChangeRequest request = new SubmitShiftChangeRequest(
                    userId, "2026-11-05", reqShiftId, curShiftId, null, "Bận việc gia đình buổi sáng");

            var responseEntity = shiftChangeController.submitShiftRequest(null, request);

            assertThat(responseEntity.getStatusCode().is2xxSuccessful()).isTrue();
            assertThat(responseEntity.getBody()).isNotNull();
            assertThat(responseEntity.getBody().getData().getReason()).isEqualTo("Bận việc gia đình buổi sáng");
            verify(employeeRequestRepository).save(any(EmployeeRequest.class));
            verify(idempotencyService).complete(anyString(), any(), any());
        }
    }

    // =========================================================================
    // 4. LEAVE BALANCE YEAR SPECIFICITY TESTS
    // =========================================================================
    @Nested
    @DisplayName("LeaveController - Leave Balance Year Alignment Invariants")
    class LeaveBalanceYearTests {

        @Mock private EmployeeRequestRepository employeeRequestRepository;
        @Mock private AttendanceRepository attendanceRepository;
        @Mock private UserShiftScheduleRepository scheduleRepository;
        @Mock private ShiftRepository shiftRepository;
        @Mock private SimpMessagingTemplate messagingTemplate;
        @Mock private AuthenticatedUserService authenticatedUserService;
        @Mock private AuditLogService auditLogService;
        @Mock private UserRepository userRepository;
        @Mock private FileStorageService fileStorageService;
        @Mock private DataScopeService dataScopeService;
        @Mock private ApprovalDecisionRepository approvalDecisionRepository;
        @Mock private AnnualLeaveService annualLeaveService;
        @Mock private OvertimePolicyService overtimePolicyService;
        @Mock private TimesheetRequestGateService timesheetRequestGateService;
        @Mock private LeaveAttendanceEffectService leaveAttendanceEffectService;
        @Mock private LateRequestIntakeService lateRequestIntakeService;
        @Mock private AttendanceService attendanceService;
        @Mock private EntityManager entityManager;

        private LeaveController leaveController;
        private User approverUser;

        @BeforeEach
        void setUp() {
            leaveController = new LeaveController(
                    employeeRequestRepository,
                    attendanceRepository,
                    scheduleRepository,
                    shiftRepository,
                    messagingTemplate,
                    authenticatedUserService,
                    auditLogService,
                    userRepository,
                    fileStorageService,
                    dataScopeService,
                    approvalDecisionRepository,
                    annualLeaveService,
                    overtimePolicyService,
                    timesheetRequestGateService,
                    leaveAttendanceEffectService,
                    lateRequestIntakeService,
                    attendanceService,
                    entityManager
            );
            approverUser = User.builder().id(999L).email("manager@company.com").fullName("Quan Ly").build();
            when(authenticatedUserService.getCurrentUser()).thenReturn(approverUser);
        }

        @Test
        @DisplayName("Leave Approval: Phê duyệt đơn nghỉ phép cấp phát quỹ phép qua AnnualLeaveService")
        void updateStatus_Approved_CalculatesBalanceUsingStartDateYear() {
            Long leaveId = 501L;
            LocalDate startDate = LocalDate.of(2027, 2, 10);
            LocalDate endDate = LocalDate.of(2027, 2, 12);

            EmployeeRequest leave = EmployeeRequest.builder()
                    .id(leaveId)
                    .user(currentUser)
                    .requestType(EmployeeRequestType.LEAVE)
                    .startDate(Date.valueOf(startDate))
                    .endDate(Date.valueOf(endDate))
                    .status(ApprovalStatus.PENDING)
                    .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.LeavePayload(
                            LeavePayPolicy.NGHI_PHEP.value(), LeavePayPolicy.NGHI_PHEP.value(),
                            false, false, false, null, null, null, null, List.of())))
                    .days(new ArrayList<>())
                    .build();

            when(employeeRequestRepository.findByIdAndRequestTypeIn(
                    leaveId, List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME)))
                    .thenReturn(Optional.of(leave));
            when(userRepository.findByIdForLeaveUpdate(currentUser.getId())).thenReturn(Optional.of(currentUser));
            when(dataScopeService.canAccessUser(currentUser.getId(), "leave:approve")).thenReturn(true);

            leaveController.updateStatus(leaveId, Map.of("status", "APPROVED"));

            // Xác minh allocate và verifyAllocationAtApproval được gọi trên AnnualLeaveService
            verify(annualLeaveService, times(1)).allocate(leave);
            verify(annualLeaveService, times(1)).verifyAllocationAtApproval(leave);
        }

        @Test
        @DisplayName("Leave Cancel: Hủy đơn nghỉ phép hoàn nguyên công qua LeaveAttendanceEffectService")
        void cancelOwn_ApprovedLeave_CalculatesBalanceUsingStartDateYear() {
            Long leaveId = 502L;
            LocalDate startDate = LocalDate.of(2027, 8, 1);
            LocalDate endDate = LocalDate.of(2027, 8, 3);

            EmployeeRequest leave = EmployeeRequest.builder()
                    .id(leaveId)
                    .user(currentUser)
                    .requestType(EmployeeRequestType.LEAVE)
                    .startDate(Date.valueOf(startDate))
                    .endDate(Date.valueOf(endDate))
                    .status(ApprovalStatus.APPROVED)
                    .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.LeavePayload(
                            LeavePayPolicy.NGHI_PHEP.value(), LeavePayPolicy.NGHI_PHEP.value(),
                            false, false, true, null, null, null, null, List.of())))
                    .days(new ArrayList<>())
                    .build();

            when(employeeRequestRepository.findByIdAndRequestTypeIn(
                    leaveId, List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME)))
                    .thenReturn(Optional.of(leave));
            when(userRepository.findByIdForLeaveUpdate(currentUser.getId())).thenReturn(Optional.of(currentUser));
            when(dataScopeService.canAccessUser(currentUser.getId(), "leave:policy_manage")).thenReturn(true);

            leaveController.cancelOwn(leaveId, new LeaveController.LeaveCancellationRequest("Hủy do đổi lịch công tác"));

            verify(leaveAttendanceEffectService, times(1)).reverse(leave);
        }
    }
}
