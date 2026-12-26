package com.attendance.module.system.recovery;

import com.attendance.enums.*;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.attendance.scheduler.AttendanceScheduler;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.PolicyChunkingService;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.ResolvedWorkday;
import com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import com.attendance.module.system.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StartupRecoveryAndAttendanceReconciliationTest {

    @Mock private UserRepository userRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private EmailService emailService;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private WorkdayResolutionCoordinator workdayResolutionCoordinator;
    @Mock private TimesheetPeriodRepository timesheetPeriodRepository;

    @Mock private PolicyRepository policyRepository;
    @Mock private PolicyKnowledgeChunkRepository chunkRepository;
    @Mock private PolicyChunkingService chunkingService;
    @Mock private EmbeddingClientFactory embeddingClientFactory;
    @Mock private EmbeddingClient embeddingClient;

    private AttendanceScheduler attendanceScheduler;
    private User employee;
    private Shift dayShift;

    @BeforeEach
    void setUp() {
        attendanceScheduler = new AttendanceScheduler(
                userRepository, attendanceRepository, emailService, scheduleRepository);
        ReflectionTestUtils.setField(attendanceScheduler, "workdayResolutionCoordinator", workdayResolutionCoordinator);
        ReflectionTestUtils.setField(attendanceScheduler, "timesheetPeriodRepository", timesheetPeriodRepository);

        employee = new User();
        employee.setId(19L);
        employee.setFullName("Đặng Hồng Nhung");
        employee.setEmail("nhung@demo.local");
        employee.setRole("ROLE_EMPLOYEE");
        employee.setStatus(AccountStatus.ACTIVE);

        dayShift = new Shift();
        dayShift.setId(5L);
        dayShift.setShiftName("Ca hành chính");
        dayShift.setStartTime(LocalTime.of(8, 0));
        dayShift.setEndTime(LocalTime.of(17, 0));
    }

    @Test
    @DisplayName("StartupRecoveryRunner: chạy đúng thứ tự và cô lập lỗi (task 1 lỗi vẫn chạy tiếp task 2)")
    void startupRecoveryRunner_isolatesFailuresAndPreservesOrder() {
        List<String> executed = new ArrayList<>();
        RecoveryTask failing = new RecoveryTask() {
            @Override public String taskName() { return "failing-task"; }
            @Override public void recover() {
                executed.add("failing-task");
                throw new IllegalStateException("Simulated failure");
            }
        };
        RecoveryTask healthy = new RecoveryTask() {
            @Override public String taskName() { return "healthy-task"; }
            @Override public void recover() { executed.add("healthy-task"); }
        };

        StartupRecoveryRunner runner = new StartupRecoveryRunner(List.of(failing, healthy));
        assertDoesNotThrow(runner::runAll);
        assertEquals(List.of("failing-task", "healthy-task"), executed);
    }

    @Test
    @DisplayName("AttendanceScheduler: quét bù nhiều ngày sau sự cố -> chỉ sinh ABSENT cho ngày thiếu, bỏ qua ngày đã chấm công & APPROVED_LEAVE, không spam email")
    void reconcileAbsencesInRange_backfillsMissingDaysWithoutEmailOrDuplicates() {
        LocalDate d1 = LocalDate.of(2026, 12, 21); // thiếu -> phải bù ABSENT
        LocalDate d2 = LocalDate.of(2026, 12, 22); // đã chấm công -> bỏ qua
        LocalDate d3 = LocalDate.of(2026, 12, 23); // đã duyệt nghỉ phép APPROVED_LEAVE -> bỏ qua

        when(timesheetPeriodRepository.findByMonthAndYear(12, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(12).year(2026).status(TimesheetPeriodStatus.OPEN).build()));
        when(userRepository.findAll()).thenReturn(List.of(employee));

        when(workdayResolutionCoordinator.resolveDay(employee, d1)).thenReturn(workday(d1, DayState.WORKDAY_ASSIGNED, false, true));
        when(workdayResolutionCoordinator.resolveDay(employee, d2)).thenReturn(workday(d2, DayState.WORKDAY_ASSIGNED, false, true));
        when(workdayResolutionCoordinator.resolveDay(employee, d3)).thenReturn(workday(d3, DayState.APPROVED_LEAVE, true, false));

        UserShiftSchedule sched1 = new UserShiftSchedule();
        sched1.setUser(employee);
        sched1.setShift(dayShift);
        sched1.setScheduleDate(Date.valueOf(d1));

        UserShiftSchedule sched2 = new UserShiftSchedule();
        sched2.setUser(employee);
        sched2.setShift(dayShift);
        sched2.setScheduleDate(Date.valueOf(d2));

        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(19L, Date.valueOf(d1))).thenReturn(List.of(sched1));
        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(19L, Date.valueOf(d2))).thenReturn(List.of(sched2));

        when(attendanceRepository.findByDate(Date.valueOf(d1))).thenReturn(List.of());
        when(attendanceRepository.findByDate(Date.valueOf(d2))).thenReturn(List.of(
                Attendance.builder().user(employee).shift(dayShift).date(Date.valueOf(d2)).status(AttendanceStatus.ON_TIME).build()
        ));
        when(attendanceRepository.findByDate(Date.valueOf(d3))).thenReturn(List.of());

        int created = attendanceScheduler.reconcileAbsencesInRange(d1, d3, false);

        assertEquals(1, created);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Attendance>> captor = ArgumentCaptor.forClass(List.class);
        verify(attendanceRepository, times(1)).saveAll(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertEquals(Date.valueOf(d1), captor.getValue().get(0).getDate());
        assertEquals(AttendanceStatus.ABSENT, captor.getValue().get(0).getStatus());
        verify(emailService, never()).sendAbsenceWarningEmail(any(), any(), any());
    }

    @Test
    @DisplayName("AttendanceScheduler: bỏ qua hoàn toàn kỳ chấm công đã LOCKED")
    void reconcileAbsenceForDate_skipsLockedTimesheetPeriod() {
        LocalDate lockedDay = LocalDate.of(2026, 11, 20);
        when(timesheetPeriodRepository.findByMonthAndYear(11, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).build()));

        int created = attendanceScheduler.reconcileAbsenceForDate(lockedDay, false);

        assertEquals(0, created);
        verify(userRepository, never()).findAll();
        verify(attendanceRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("PolicyEmbeddingService.ensureActivePoliciesIndexed: đủ chunk đúng chiều 384 -> bỏ qua reindex (0 lần gọi embed)")
    void ensureActivePoliciesIndexed_skipsWhenAllChunksUpToDate() {
        Policy p1 = new Policy();
        p1.setId(1L);
        p1.setTitle("Quy chế 1");
        p1.setIsActive(true);

        PolicyKnowledgeChunk c1 = new PolicyKnowledgeChunk();
        c1.setPolicy(p1);
        c1.setEmbeddingVector(new float[384]);

        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(p1));
        when(embeddingClientFactory.getClient()).thenReturn(embeddingClient);
        when(embeddingClient.getDimension()).thenReturn(384);
        when(chunkRepository.findAll()).thenReturn(List.of(c1));

        PolicyEmbeddingService svc = new PolicyEmbeddingService(
                policyRepository, chunkRepository, chunkingService, embeddingClientFactory);

        int count = svc.ensureActivePoliciesIndexed();

        assertEquals(1, count);
        verifyNoMoreInteractions(embeddingClient);
        verifyNoInteractions(chunkingService);
    }

    @Test
    @DisplayName("AttendanceScheduler.recoverAt: khởi động lại SAU 23:00 (trượt mốc cron 23:00) -> quét bù luôn cả ngày hôm nay")
    void recoverAt_after2300_includesToday() {
        LocalDate dec25 = LocalDate.of(2026, 12, 25);
        when(timesheetPeriodRepository.findByMonthAndYear(11, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).build()));
        when(timesheetPeriodRepository.findByMonthAndYear(12, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(12).year(2026).status(TimesheetPeriodStatus.OPEN).build()));
        when(userRepository.findAll()).thenReturn(List.of(employee));
        when(attendanceRepository.findByDate(any())).thenReturn(List.of());
        when(attendanceRepository.findAllActiveCheckInsForCheckOut(19L)).thenReturn(List.of());
        when(workdayResolutionCoordinator.resolveDay(eq(employee), any())).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(1);
            return workday(d, DayState.WORKDAY_ASSIGNED, false, true);
        });
        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(19L), any())).thenReturn(List.of());

        UserShiftSchedule sched25 = new UserShiftSchedule();
        sched25.setUser(employee);
        sched25.setShift(dayShift);
        sched25.setScheduleDate(Date.valueOf(dec25));
        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(19L, Date.valueOf(dec25)))
                .thenReturn(List.of(sched25));

        attendanceScheduler.recoverAt(LocalDateTime.of(2026, 12, 25, 23, 30));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Attendance>> captor = ArgumentCaptor.forClass(List.class);
        verify(attendanceRepository, times(1)).saveAll(captor.capture());
        assertEquals(Date.valueOf(dec25), captor.getValue().get(0).getDate());
        assertEquals(AttendanceStatus.ABSENT, captor.getValue().get(0).getStatus());
        verify(emailService, never()).sendAbsenceWarningEmail(any(), any(), any());
    }

    @Test
    @DisplayName("AttendanceScheduler.recoverAt: khởi động lại TRƯỚC 23:00 (vd 22:30) -> chỉ quét tới hôm qua, không chốt sớm hôm nay")
    void recoverAt_before2300_stopsAtYesterday() {
        LocalDate dec25 = LocalDate.of(2026, 12, 25);
        when(timesheetPeriodRepository.findByMonthAndYear(11, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).build()));
        when(timesheetPeriodRepository.findByMonthAndYear(12, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(12).year(2026).status(TimesheetPeriodStatus.OPEN).build()));
        when(userRepository.findAll()).thenReturn(List.of(employee));
        when(attendanceRepository.findByDate(any())).thenReturn(List.of());
        when(attendanceRepository.findAllActiveCheckInsForCheckOut(19L)).thenReturn(List.of());
        when(workdayResolutionCoordinator.resolveDay(eq(employee), any())).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(1);
            return workday(d, DayState.WORKDAY_ASSIGNED, false, true);
        });
        when(scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(eq(19L), any())).thenReturn(List.of());

        attendanceScheduler.recoverAt(LocalDateTime.of(2026, 12, 25, 22, 30));

        verify(attendanceRepository, never()).findByDate(Date.valueOf(dec25));
        verify(attendanceRepository, never()).saveAll(any());
    }

    private ResolvedWorkday workday(LocalDate d, DayState state, boolean dayOff, boolean working) {
        return new ResolvedWorkday(d, state, WorkScheduleMode.STANDARD_FIXED,
                dayOff, working, false, false, working, state.name(), null, null, null, List.of(), dayShift,
                state == DayState.APPROVED_LEAVE);
    }
}
