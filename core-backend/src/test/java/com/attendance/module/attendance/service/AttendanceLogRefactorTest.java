package com.attendance.module.attendance.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceLogEventType;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.AttendanceVerifyMethod;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceLog;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.system.service.SystemMetadataService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceLogRefactorTest {

    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceLogRepository attendanceLogRepository;
    @Mock private UserShiftScheduleRepository userShiftScheduleRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private OvertimePolicyService overtimePolicyService;
    @Mock private FileStorageService fileStorageService;
    @Mock private SystemMetadataService systemMetadataService;

    @InjectMocks
    private AttendanceService attendanceService;

    private User employee;
    private Shift shift;

    @BeforeEach
    void setUp() {
        Branch branch = Branch.builder().id(3L).branchName("Trụ sở chính").build();
        employee = User.builder().id(11L).fullName("Nguyễn Văn A").branch(branch).build();
        shift = Shift.builder().id(7L).shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).breakDurationMinutes(60).build();
    }

    @Test
    @DisplayName("saveCheckIn tạo Attendance chuẩn và log CHECK_IN sang attendance_logs")
    void saveCheckInCreatesCheckInLog() {
        when(systemMetadataService.getIntConfig(eq("attendance_grace_period_late_minutes"), anyInt())).thenReturn(5);
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(11L), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().user(employee).shift(shift).build()));
        when(attendanceRepository.findByUserIdAndDateAndShiftId(eq(11L), any(Date.class), eq(7L)))
                .thenReturn(Optional.empty());
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> {
            Attendance a = inv.getArgument(0);
            a.setId(101L);
            return a;
        });

        Attendance saved = attendanceService.saveCheckIn(employee, "/uploads/checkin.jpg", 7L);

        assertThat(saved.getId()).isEqualTo(101L);
        ArgumentCaptor<AttendanceLog> captor = ArgumentCaptor.forClass(AttendanceLog.class);
        verify(attendanceLogRepository).save(captor.capture());
        AttendanceLog log = captor.getValue();
        assertThat(log.getAttendanceId()).isEqualTo(101L);
        assertThat(log.getEventType()).isEqualTo(AttendanceLogEventType.CHECK_IN);
        assertThat(log.getVerifyMethod()).isEqualTo(AttendanceVerifyMethod.FACE_GPS);
        assertThat(log.getBranchId()).isEqualTo(3L);
        assertThat(log.getSnapshotPath()).isEqualTo("/uploads/checkin.jpg");
    }

    @Test
    @DisplayName("saveCheckOutRecord lưu workedMinutes và tạo log CHECK_OUT tương ứng")
    void saveCheckOutRecordSetsWorkedMinutesAndCreatesLog() {
        LocalDate today = LocalDate.now();
        Attendance active = Attendance.builder()
                .id(202L)
                .user(employee)
                .shift(shift)
                .date(Date.valueOf(today))
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(today, LocalTime.of(8, 0))))
                .status(AttendanceStatus.ON_TIME)
                .build();

        when(attendanceRepository.findActiveCheckInForCheckOut(11L)).thenReturn(Optional.of(active));
        when(overtimePolicyService.dayType(today)).thenReturn("WORKDAY");
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStartDateAndStatus(
                EmployeeRequestType.OVERTIME, 11L, Date.valueOf(today), ApprovalStatus.APPROVED))
                .thenReturn(Collections.emptyList());
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> inv.getArgument(0));

        Attendance result = attendanceService.saveCheckOutRecord(employee, "/uploads/checkout.jpg");

        assertThat(result.getWorkedMinutes()).isNotNull().isGreaterThanOrEqualTo(0);
        ArgumentCaptor<AttendanceLog> captor = ArgumentCaptor.forClass(AttendanceLog.class);
        verify(attendanceLogRepository).save(captor.capture());
        AttendanceLog log = captor.getValue();
        assertThat(log.getAttendanceId()).isEqualTo(202L);
        assertThat(log.getEventType()).isEqualTo(AttendanceLogEventType.CHECK_OUT);
        assertThat(log.getVerifyMethod()).isEqualTo(AttendanceVerifyMethod.FACE_GPS);
        assertThat(log.getSnapshotPath()).isEqualTo("/uploads/checkout.jpg");
    }

    @Test
    @DisplayName("uploadAndAttachSnapshotAsync cập nhật snapshotPath trên bản ghi attendance_logs tương ứng")
    void uploadAndAttachSnapshotAsyncUpdatesLog() {
        AttendanceLog existing = AttendanceLog.builder()
                .id(555L)
                .attendanceId(303L)
                .eventType(AttendanceLogEventType.CHECK_OUT)
                .build();
        when(fileStorageService.saveSnapshot("base64-frame", "snapshot_out", 11L))
                .thenReturn("https://cdn.example/out.jpg");
        when(attendanceLogRepository.findTopByAttendanceIdAndEventTypeOrderByEventTimeDescIdDesc(
                303L, AttendanceLogEventType.CHECK_OUT)).thenReturn(Optional.of(existing));

        attendanceService.uploadAndAttachSnapshotAsync(303L, true, "base64-frame", 11L);

        verify(attendanceLogRepository).updateSnapshotPath(555L, "https://cdn.example/out.jpg");
    }

    @Test
    @DisplayName("enrichLatestLogMetadata bổ sung latitude, longitude và ipAddress lên log mới nhất")
    void enrichLatestLogMetadataUpdatesCoordinatesAndIp() {
        AttendanceLog existing = AttendanceLog.builder()
                .id(777L)
                .attendanceId(404L)
                .eventType(AttendanceLogEventType.CHECK_IN)
                .verifyMethod(AttendanceVerifyMethod.FACE_GPS)
                .build();
        when(attendanceLogRepository.findTopByAttendanceIdAndEventTypeOrderByEventTimeDescIdDesc(
                404L, AttendanceLogEventType.CHECK_IN)).thenReturn(Optional.of(existing));

        attendanceService.enrichLatestLogMetadata(404L, AttendanceLogEventType.CHECK_IN, 21.0285, 105.8542, "10.0.0.5");

        verify(attendanceLogRepository).save(existing);
        assertThat(existing.getLatitude()).isEqualTo(21.0285);
        assertThat(existing.getLongitude()).isEqualTo(105.8542);
        assertThat(existing.getIpAddress()).isEqualTo("10.0.0.5");
    }
}
