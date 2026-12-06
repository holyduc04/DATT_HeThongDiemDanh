package com.attendance.module.attendance.verification;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceLog;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminVerificationReviewServiceTest {

    @Mock private FaceVerificationJobRepository jobRepository;
    @Mock private FaceVerificationMessageRepository messageRepository;
    @Mock private UserRepository userRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private AuthenticatedUserService authenticatedUserService;
    @Mock private DataScopeService dataScopeService;
    @Mock private AttendanceService attendanceService;
    @Mock private TimesheetRequestGateService timesheetRequestGateService;
    @Mock private FileStorageService fileStorageService;
    @Mock private AuditLogService auditLogService;
    @Mock private VerificationNotifier notifier;

    private AdminVerificationReviewService reviewService;
    private User admin;
    private User employee;

    @BeforeEach
    void setUp() {
        reviewService = new AdminVerificationReviewService(
                jobRepository, messageRepository, userRepository, shiftRepository,
                authenticatedUserService, dataScopeService, attendanceService,
                timesheetRequestGateService, fileStorageService, auditLogService,
                notifier, new ObjectMapper().findAndRegisterModules()
        );
        admin = User.builder().id(1L).email("admin@congty.com").build();
        employee = User.builder().id(20L).email("emp@congty.com")
                .departmentEntity(Department.builder().id(5L).departmentName("Kỹ thuật").build())
                .faceEncoding("[0.1,0.2]").build();
    }

    @Test
    void manualApprove_BlocksSelfApprovalAndAppliesOriginalCapturedAt() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(employee);
        FaceVerificationJob selfJob = FaceVerificationJob.builder()
                .id(1L).jobUuid("job-self").userId(20L).status(FaceVerificationJobStatus.FAILED_SYSTEM).build();
        when(jobRepository.findByJobUuidForUpdate("job-self")).thenReturn(Optional.of(selfJob));
        when(dataScopeService.canAccessUser(20L, "attendance:approve_remote")).thenReturn(true);

        AppException selfEx = assertThrows(AppException.class,
                () -> reviewService.manualApprove("job-self", "Tự duyệt"));
        assertEquals(ErrorCode.AUTH_FORBIDDEN, selfEx.getErrorCode());

        // Now admin approves employee's failed job
        when(authenticatedUserService.getCurrentUser()).thenReturn(admin);
        LocalDateTime capturedAt = LocalDateTime.of(2026, 12, 6, 8, 1, 0);
        FaceVerificationJob job = FaceVerificationJob.builder()
                .id(2L).jobUuid("job-emp").userId(20L).shiftId(1L)
                .workDate(Date.valueOf(LocalDate.of(2026, 12, 6)))
                .eventType(AttendanceLogEventType.CHECK_IN)
                .capturedAt(capturedAt)
                .frameKeysJson("[\"k0\",\"k1\",\"k2\"]")
                .status(FaceVerificationJobStatus.FAILED_VERIFY)
                .build();
        when(jobRepository.findByJobUuidForUpdate("job-emp")).thenReturn(Optional.of(job));
        when(userRepository.findById(20L)).thenReturn(Optional.of(employee));
        when(fileStorageService.buildObjectUrl("k0")).thenReturn("http://localhost:9000/attendance/k0");
        when(attendanceService.saveCheckInAt(eq(employee), eq(1L), eq(capturedAt), isNull(), isNull(),
                eq("http://localhost:9000/attendance/k0"), eq(AttendanceVerifyMethod.MANUAL), contains("Camera mờ")))
                .thenReturn(new AttendanceService.AttendanceApplyResult(
                        Attendance.builder().id(800L).build(),
                        AttendanceLog.builder().id(900L).build()));
        when(jobRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(notifier.toStatusDto(any(), any())).thenReturn(new VerificationDtos.VerificationJobStatusDto(
                "job-emp", "MANUALLY_OVERRIDDEN", "CHECK_IN", null, "OK", capturedAt, 800L, 900L, null, null, null));

        var dto = reviewService.manualApprove("job-emp", "Camera mờ ánh sáng yếu");

        assertEquals("MANUALLY_OVERRIDDEN", dto.status());
        assertEquals(800L, job.getAttendanceId());
        assertEquals(900L, job.getAttendanceLogId());
        verify(timesheetRequestGateService).assertOpenForRequest(LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 6), 5L);
        verify(auditLogService).record(eq("FACE_VERIFICATION_MANUAL_APPROVE"), eq("FaceVerificationJob"), eq(2L), eq(admin), eq("FAILED_VERIFY"), contains("Camera mờ"));
    }

    @Test
    void retryJob_CreatesNewOutboxMessageAndResetsStatus() {
        when(authenticatedUserService.getCurrentUser()).thenReturn(admin);
        when(dataScopeService.canAccessUser(20L, "attendance:approve_remote")).thenReturn(true);
        when(userRepository.findById(20L)).thenReturn(Optional.of(employee));

        FaceVerificationJob job = FaceVerificationJob.builder()
                .id(3L).jobUuid("job-retry").userId(20L).shiftId(1L)
                .eventType(AttendanceLogEventType.CHECK_IN)
                .capturedAt(LocalDateTime.now())
                .frameKeysJson("[\"k0\",\"k1\",\"k2\"]")
                .status(FaceVerificationJobStatus.FAILED_SYSTEM)
                .retryCount(2)
                .build();
        when(jobRepository.findByJobUuidForUpdate("job-retry")).thenReturn(Optional.of(job));
        when(jobRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(notifier.toStatusDto(any(), any())).thenReturn(new VerificationDtos.VerificationJobStatusDto(
                "job-retry", "PENDING_PUBLISH", "CHECK_IN", null, "Queued", job.getCapturedAt(), null, null, null, null, null));

        var dto = reviewService.retryJob("job-retry");

        assertEquals("PENDING_PUBLISH", dto.status());
        assertEquals(3, job.getRetryCount());
        verify(messageRepository).save(argThat(m -> m.getDirection() == FaceVerificationMessageDirection.OUTBOX_REQUEST && m.getAttemptNo() == 4));
        verify(auditLogService).record(eq("FACE_VERIFICATION_RETRY"), eq("FaceVerificationJob"), eq(3L), eq(admin), eq("FAILED_SYSTEM"), contains("retry=3"));
    }
}
