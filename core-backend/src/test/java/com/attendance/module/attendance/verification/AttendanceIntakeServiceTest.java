package com.attendance.module.attendance.verification;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.LocationService;
import com.attendance.module.attendance.statemachine.AttendanceContext;
import com.attendance.module.attendance.statemachine.AttendanceState;
import com.attendance.module.attendance.statemachine.AttendanceStateFactory;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.system.service.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceIntakeServiceTest {

    @Mock private FaceVerificationJobRepository jobRepository;
    @Mock private FaceVerificationMessageRepository messageRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceService attendanceService;
    @Mock private LocationService locationService;
    @Mock private AttendanceStateFactory stateFactory;
    @Mock private FileStorageService fileStorageService;

    private AttendanceIntakeService intakeService;
    private User user;

    @BeforeEach
    void setUp() {
        intakeService = new AttendanceIntakeService(
                jobRepository,
                messageRepository,
                attendanceRepository,
                attendanceService,
                locationService,
                stateFactory,
                fileStorageService,
                new ObjectMapper().findAndRegisterModules()
        );
        user = User.builder()
                .id(10L)
                .fullName("Nguyễn Văn A")
                .faceEncoding("[0.1, 0.2, 0.3]")
                .build();
    }

    @Test
    void intakeCheckIn_UploadsFramesSavesJobAndOutboxMessageWithoutCallingAttendance() {
        AttendanceState state = mock(AttendanceState.class);
        when(state.canCheckIn()).thenReturn(true);
        AttendanceContext ctx = mock(AttendanceContext.class);
        when(ctx.getCurrentState()).thenReturn(state);

        when(locationService.validateGps(anyMap(), eq("Check-in"))).thenReturn(null);
        when(stateFactory.createContextForUser(user)).thenReturn(ctx);
        when(attendanceService.getScheduledShift(eq(user), any(Date.class), eq(1L)))
                .thenReturn(Shift.builder().id(1L).shiftName("Ca sáng").build());
        when(attendanceRepository.findByUserIdAndDateAndShiftId(eq(10L), any(Date.class), eq(1L)))
                .thenReturn(Optional.empty());
        when(jobRepository.existsActiveJob(eq(10L), any(Date.class), eq(1L), eq(AttendanceLogEventType.CHECK_IN), anyCollection()))
                .thenReturn(false);
        when(fileStorageService.saveVerificationFrame(anyString(), anyInt(), anyString()))
                .thenAnswer(inv -> "verification-jobs/" + inv.getArgument(0) + "/f" + inv.getArgument(1) + ".jpg");
        when(jobRepository.save(any(FaceVerificationJob.class))).thenAnswer(inv -> {
            FaceVerificationJob j = inv.getArgument(0);
            j.setId(99L);
            return j;
        });

        var dto = intakeService.intake(
                user,
                AttendanceLogEventType.CHECK_IN,
                1L,
                List.of("frame-a", "frame-b", "frame-c"),
                21.02,
                105.81,
                "idem-1");

        assertNotNull(dto.jobUuid());
        assertEquals(FaceVerificationJobStatus.PENDING_PUBLISH.name(), dto.status());
        assertNotNull(dto.capturedAt());

        verify(attendanceService, never()).saveCheckInAt(any(), any(), any(), any(), any(), any(), any(), any());
        ArgumentCaptor<FaceVerificationMessage> msgCaptor = ArgumentCaptor.forClass(FaceVerificationMessage.class);
        verify(messageRepository).save(msgCaptor.capture());
        assertEquals(FaceVerificationMessageDirection.OUTBOX_REQUEST, msgCaptor.getValue().getDirection());
        assertEquals(FaceVerificationDeliveryStatus.PENDING, msgCaptor.getValue().getDeliveryStatus());
        assertEquals(99L, msgCaptor.getValue().getJobId());
    }

    @Test
    void intakeCheckOut_BlockedWithConflictWhileCheckInJobInFlight() {
        AttendanceContext ctx = mock(AttendanceContext.class);
        when(ctx.getAttendance()).thenReturn(null);

        when(locationService.validateGps(anyMap(), eq("Check-out"))).thenReturn(null);
        when(stateFactory.createContextForUser(user)).thenReturn(ctx);
        when(jobRepository.existsActiveJob(eq(10L), any(Date.class), eq(1L), eq(AttendanceLogEventType.CHECK_IN), anyCollection()))
                .thenReturn(true);

        AppException ex = assertThrows(AppException.class, () ->
                intakeService.intake(
                        user,
                        AttendanceLogEventType.CHECK_OUT,
                        1L,
                        List.of("f1", "f2", "f3"),
                        21.02,
                        105.81,
                        null));
        assertEquals(ErrorCode.VERIFICATION_JOB_IN_PROGRESS, ex.getErrorCode());
    }

    @Test
    void intake_RejectsIdenticalReplayFrames() {
        when(locationService.validateGps(anyMap(), eq("Check-in"))).thenReturn(null);
        AppException ex = assertThrows(AppException.class, () ->
                intakeService.intake(
                        user,
                        AttendanceLogEventType.CHECK_IN,
                        1L,
                        List.of("same", "same", "same"),
                        21.02,
                        105.81,
                        null));
        assertEquals(ErrorCode.FACE_SPOOF_DETECTED, ex.getErrorCode());
    }
}
