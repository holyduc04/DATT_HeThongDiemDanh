package com.attendance.module.attendance.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.statemachine.AttendanceStateFactory;
import com.attendance.module.attendance.statemachine.AwaitingCheckInState;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.system.service.SystemMetadataService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceCheckInWindowTest {

    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceLogRepository attendanceLogRepository;
    @Mock private UserShiftScheduleRepository userShiftScheduleRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private OvertimePolicyService overtimePolicyService;
    @Mock private FileStorageService fileStorageService;
    @Mock private SystemMetadataService systemMetadataService;

    private AttendanceService attendanceService;
    private User user;
    private Shift dayShift;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        attendanceService = new AttendanceService(
                attendanceRepository,
                attendanceLogRepository,
                userShiftScheduleRepository,
                shiftRepository,
                employeeRequestRepository,
                overtimePolicyService,
                fileStorageService,
                systemMetadataService
        );
        user = User.builder().id(11L).fullName("Nhân viên ca ngày").build();
        dayShift = Shift.builder()
                .id(7L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .build();
        today = LocalDate.of(2026, 12, 10);
    }

    @Test
    void assertWithinCheckInWindow_RejectsAfterShiftEndWithoutApprovedOt() {
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                eq(EmployeeRequestType.OVERTIME), eq(11L), eq(Date.valueOf(today)), eq(ApprovalStatus.APPROVED)))
                .thenReturn(List.of());

        AppException ex = assertThrows(AppException.class, () ->
                attendanceService.assertWithinCheckInWindow(
                        dayShift, user, LocalDateTime.of(today, LocalTime.of(23, 17)), Date.valueOf(today)));

        assertEquals(ErrorCode.OUTSIDE_SHIFT_TIME, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("Ca hành chính"));
    }

    @Test
    void assertWithinCheckInWindow_AllowsWithinShiftHours() {
        assertDoesNotThrow(() ->
                attendanceService.assertWithinCheckInWindow(
                        dayShift, user, LocalDateTime.of(today, LocalTime.of(16, 30)), Date.valueOf(today)));
    }

    @Test
    void assertWithinCheckInWindow_AllowsAfterShiftEndWhenApprovedOtActive() {
        EmployeeRequest otRequest = EmployeeRequest.builder()
                .id(55L)
                .payloadJson("{\"otShiftId\":7,\"otStartAt\":\"2026-12-10T17:30:00\",\"otEndAt\":\"2026-12-10T23:30:00\"}")
                .build();
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                eq(EmployeeRequestType.OVERTIME), eq(11L), eq(Date.valueOf(today)), eq(ApprovalStatus.APPROVED)))
                .thenReturn(List.of(otRequest));

        assertDoesNotThrow(() ->
                attendanceService.assertWithinCheckInWindow(
                        dayShift, user, LocalDateTime.of(today, LocalTime.of(23, 17)), Date.valueOf(today)));
    }

    @Test
    void evaluateTodayCheckInWindow_ReportsOutsideWindowWhenUnrecordedShiftAlreadyEnded() {
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(11L), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().user(user).shift(dayShift).build()));
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(11L), any(Date.class)))
                .thenReturn(List.of(Attendance.builder().shift(dayShift).status(AttendanceStatus.REJECTED).build()));
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                eq(EmployeeRequestType.OVERTIME), eq(11L), any(Date.class), eq(ApprovalStatus.APPROVED)))
                .thenReturn(List.of());

        var window = attendanceService.evaluateTodayCheckInWindow(
                user, LocalDateTime.of(today, LocalTime.of(23, 17)));

        assertTrue(window.outsideShiftWindow());
        assertEquals(dayShift, window.referenceShift());
        assertNotNull(window.message());
    }

    @Test
    void calculateActualWorkingMinutes_DoesNotDoubleCountOvertimeOnlyShift() {
        Shift nightShift = Shift.builder()
                .id(8L)
                .shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0))
                .build();
        EmployeeRequest otRequest = EmployeeRequest.builder()
                .id(56L)
                .payloadJson("{\"otShiftId\":8,\"otStartAt\":\"2026-12-10T22:00:00\",\"otEndAt\":\"2026-12-11T00:00:00\"}")
                .build();
        when(overtimePolicyService.dayType(today)).thenReturn("WORKDAY");
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateAndShiftId(11L, Date.valueOf(today), 8L))
                .thenReturn(Optional.empty());
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                EmployeeRequestType.OVERTIME, 11L, Date.valueOf(today), ApprovalStatus.APPROVED))
                .thenReturn(List.of(otRequest));

        int worked = attendanceService.calculateActualWorkingMinutes(
                LocalDateTime.of(2026, 12, 10, 22, 0),
                LocalDateTime.of(2026, 12, 11, 0, 0),
                nightShift,
                user,
                Date.valueOf(today));

        assertEquals(120, worked);
    }

    @Test
    void evaluateTodayCheckInWindow_AllowsApprovedOvertimeOnlyShiftAfterMainShiftEnded() {
        Shift nightShift = Shift.builder()
                .id(8L)
                .shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0))
                .build();
        EmployeeRequest otRequest = EmployeeRequest.builder()
                .id(57L)
                .payloadJson("{\"otShiftId\":8,\"otStartAt\":\"2026-12-10T22:00:00\",\"otEndAt\":\"2026-12-11T00:00:00\"}")
                .build();
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(11L), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().user(user).shift(dayShift).build()));
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                eq(EmployeeRequestType.OVERTIME), eq(11L), eq(Date.valueOf(today)), eq(ApprovalStatus.APPROVED)))
                .thenReturn(List.of(otRequest));
        when(shiftRepository.findById(8L)).thenReturn(Optional.of(nightShift));
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(11L), any(Date.class)))
                .thenReturn(List.of(Attendance.builder().shift(dayShift).status(AttendanceStatus.ON_TIME).build()));

        var window = attendanceService.evaluateTodayCheckInWindow(
                user, LocalDateTime.of(today, LocalTime.of(22, 15)));

        assertFalse(window.outsideShiftWindow());
        assertEquals(nightShift, window.referenceShift());
    }

    @Test
    void attendanceStateFactory_OpensCheckInWhenMainShiftCompletedAndApprovedOtRemains() {
        Shift nightShift = Shift.builder()
                .id(8L)
                .shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0))
                .build();
        EmployeeRequest otRequest = EmployeeRequest.builder()
                .id(58L)
                .payloadJson("{\"otShiftId\":8,\"otStartAt\":\"2026-12-11T21:00:00\",\"otEndAt\":\"2026-12-12T06:00:00\"}")
                .build();
        Attendance completedMain = Attendance.builder()
                .id(901L)
                .shift(dayShift)
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(java.sql.Timestamp.valueOf(LocalDateTime.now().withHour(8).withMinute(0)))
                .checkOutTime(java.sql.Timestamp.valueOf(LocalDateTime.now().withHour(17).withMinute(0)))
                .build();
        when(attendanceRepository.findActiveCheckInForCheckOut(11L)).thenReturn(Optional.empty());
        when(attendanceRepository.findByUserIdAndDateOrderByCheckInTimeDesc(eq(11L), any(Date.class)))
                .thenReturn(List.of(completedMain));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(11L), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().user(user).shift(dayShift).build()));
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                eq(EmployeeRequestType.OVERTIME), eq(11L), any(Date.class), eq(ApprovalStatus.APPROVED)))
                .thenReturn(List.of(otRequest));
        when(shiftRepository.findById(8L)).thenReturn(Optional.of(nightShift));

        AttendanceStateFactory factory = new AttendanceStateFactory(
                attendanceService, attendanceRepository, userShiftScheduleRepository);
        var context = factory.createContextForUser(user);

        assertInstanceOf(AwaitingCheckInState.class, context.getCurrentState());
        assertTrue(context.getCurrentState().canCheckIn());
    }
}
