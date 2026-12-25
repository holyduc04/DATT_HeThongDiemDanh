package com.attendance.module.attendance.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.UserRole;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.scheduler.AttendanceScheduler;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.system.service.FileStorageService;
import com.attendance.module.system.service.SystemMetadataService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử chạy THẬT trên {@link AttendanceService} và {@link AttendanceScheduler}
 * (không mock logic tính toán của chính service đang test) nối với {@link EffectiveDayRuleService}:
 * - Check-in LATE / ON_TIME với overrideStartTime & waiveLate
 * - Check-out EARLY_LEAVE / ON_TIME với overrideEndTime & waiveEarlyLeave
 * - calculateActualWorkingMinutes kẹp khung giờ về sớm, nửa ca sáng, bảo vệ ca đêm
 * - isRemoteWithoutGpsAllowed theo phạm vi chi nhánh
 * - AttendanceScheduler không đánh ABSENT vào ngày ngừng việc / lễ riêng chi nhánh Đà Nẵng nhưng vẫn đánh ABSENT Hà Nội
 */
@ExtendWith(MockitoExtension.class)
class AttendanceRuleAndSchedulerTest {

    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceLogRepository attendanceLogRepository;
    @Mock private UserShiftScheduleRepository userShiftScheduleRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private OvertimePolicyService overtimePolicyService;
    @Mock private FileStorageService fileStorageService;
    @Mock private SystemMetadataService systemMetadataService;
    @Mock private CalendarExceptionRepository calendarExceptionRepository;
    @Mock private UserRepository userRepository;
    @Mock private EmailService emailService;

    private WorkingDayService workingDayService;
    private EffectiveDayRuleService effectiveDayRuleService;
    private AttendanceService attendanceService;
    private AttendanceScheduler attendanceScheduler;

    private Shift dayShift;
    private Shift nightShift;
    private Branch hanoiBranch;
    private Branch danangBranch;
    private Department engDept;
    private User hanoiUser;
    private User danangUser;

    @BeforeEach
    void setUp() {
        workingDayService = new WorkingDayService("1,2,3,4,5");
        effectiveDayRuleService = new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);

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
        ReflectionTestUtils.setField(attendanceService, "effectiveDayRuleService", effectiveDayRuleService);
        ReflectionTestUtils.setField(attendanceService, "gracePeriodMinutes", 5);

        attendanceScheduler = new AttendanceScheduler(
                userRepository,
                attendanceRepository,
                emailService,
                userShiftScheduleRepository
        );

        dayShift = Shift.builder()
                .id(1L).shiftCode("HC").shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0)).breakEndTime(LocalTime.of(13, 0))
                .breakDurationMinutes(60).isOvernight(false).status(AccountStatus.ACTIVE).build();

        nightShift = Shift.builder()
                .id(2L).shiftCode("DEM").shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0))
                .breakDurationMinutes(0).isOvernight(true).status(AccountStatus.ACTIVE).build();

        hanoiBranch = Branch.builder().id(1L).branchName("Hà Nội").build();
        danangBranch = Branch.builder().id(2L).branchName("Đà Nẵng").build();
        engDept = Department.builder().id(10L).departmentName("Kỹ thuật").build();

        hanoiUser = User.builder()
                .id(101L).fullName("NV Hà Nội").email("hn@company.vn")
                .role(UserRole.EMPLOYEE.name()).status(AccountStatus.ACTIVE)
                .branch(hanoiBranch).departmentEntity(engDept).build();
        danangUser = User.builder()
                .id(102L).fullName("NV Đà Nẵng").email("dn@company.vn")
                .role(UserRole.EMPLOYEE.name()).status(AccountStatus.ACTIVE)
                .branch(danangBranch).departmentEntity(engDept).build();

        lenient().when(systemMetadataService.getIntConfig(anyString(), anyInt())).thenAnswer(inv -> inv.getArgument(1));
    }

    @Test
    @DisplayName("1. AttendanceService.evaluateCheckInStatus: tôn trọng overrideStartTime, gracePeriod và waiveLate")
    void evaluateCheckInStatus_respectsOverrideStartAndWaiveLate() {
        LocalDate normalDay = LocalDate.of(2025, 7, 1);   // Thứ 3
        LocalDate stormNoWaive = LocalDate.of(2025, 7, 2); // Thứ 4: vào 09:00, không waiveLate
        LocalDate stormWaive = LocalDate.of(2025, 7, 3);   // Thứ 5: vào 09:00, waiveLate=true

        CalendarException exNoWaive = CalendarException.builder()
                .id(1L).title("Vào muộn 09:00").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(stormNoWaive).endDate(stormNoWaive)
                .isWorkingDay(true).countsInNominalWorkdays(true)
                .overrideStartTime(LocalTime.of(9, 0)).waiveLate(false)
                .excusePayRate(BigDecimal.ONE).otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        CalendarException exWaive = CalendarException.builder()
                .id(2L).title("Vào muộn 09:00 miễn phạt trễ").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(stormWaive).endDate(stormWaive)
                .isWorkingDay(true).countsInNominalWorkdays(true)
                .overrideStartTime(LocalTime.of(9, 0)).waiveLate(true)
                .excusePayRate(BigDecimal.ONE).otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(exNoWaive, exWaive));

        // Ngày thường: 08:05 -> ON_TIME; 08:06 -> LATE
        assertThat(attendanceService.evaluateCheckInStatus(dayShift, danangUser, Date.valueOf(normalDay), normalDay.atTime(8, 5)))
                .isEqualTo(AttendanceStatus.ON_TIME);
        assertThat(attendanceService.evaluateCheckInStatus(dayShift, danangUser, Date.valueOf(normalDay), normalDay.atTime(8, 6)))
                .isEqualTo(AttendanceStatus.LATE);

        // Ngày vào 09:00 không waiveLate: 09:04 -> ON_TIME; 09:10 -> LATE
        assertThat(attendanceService.evaluateCheckInStatus(dayShift, danangUser, Date.valueOf(stormNoWaive), stormNoWaive.atTime(9, 4)))
                .isEqualTo(AttendanceStatus.ON_TIME);
        assertThat(attendanceService.evaluateCheckInStatus(dayShift, danangUser, Date.valueOf(stormNoWaive), stormNoWaive.atTime(9, 10)))
                .isEqualTo(AttendanceStatus.LATE);

        // Ngày waiveLate=true: 09:45 vẫn ON_TIME
        assertThat(attendanceService.evaluateCheckInStatus(dayShift, danangUser, Date.valueOf(stormWaive), stormWaive.atTime(9, 45)))
                .isEqualTo(AttendanceStatus.ON_TIME);
    }

    @Test
    @DisplayName("2. AttendanceService.calculateAndSetCheckOutStatus: về sớm 15:00 không bị EARLY_LEAVE; waiveEarlyLeave miễn phạt")
    void calculateAndSetCheckOutStatus_respectsOverrideEndAndWaiveEarlyLeave() {
        LocalDate earlyOutDay = LocalDate.of(2025, 7, 4); // Thứ 6: về sớm 15:00
        LocalDate waiveEarlyDay = LocalDate.of(2025, 7, 7); // Thứ 2: miễn phạt về sớm

        CalendarException exEarlyOut = CalendarException.builder()
                .id(3L).title("Về sớm 15:00").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(earlyOutDay).endDate(earlyOutDay)
                .isWorkingDay(true).countsInNominalWorkdays(true)
                .overrideEndTime(LocalTime.of(15, 0)).waiveEarlyLeave(false)
                .excusePayRate(BigDecimal.ONE).otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        CalendarException exWaiveEarly = CalendarException.builder()
                .id(4L).title("Miễn phạt về sớm").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(waiveEarlyDay).endDate(waiveEarlyDay)
                .isWorkingDay(true).countsInNominalWorkdays(true)
                .waiveEarlyLeave(true)
                .excusePayRate(BigDecimal.ONE).otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(exEarlyOut, exWaiveEarly));

        // Check-out đúng 15:00 ngày về sớm -> giữ nguyên ON_TIME
        Attendance attOnTime = Attendance.builder().user(danangUser).shift(dayShift).status(AttendanceStatus.ON_TIME).build();
        attendanceService.calculateAndSetCheckOutStatus(attOnTime, danangUser, earlyOutDay.atTime(15, 0), Date.valueOf(earlyOutDay));
        assertThat(attOnTime.getStatus()).isEqualTo(AttendanceStatus.ON_TIME);

        // Check-out 14:40 ngày về sớm -> bị EARLY_LEAVE (sáng đã LATE -> LATE_AND_EARLY_LEAVE)
        Attendance attLateAndEarly = Attendance.builder().user(danangUser).shift(dayShift).status(AttendanceStatus.LATE).build();
        attendanceService.calculateAndSetCheckOutStatus(attLateAndEarly, danangUser, earlyOutDay.atTime(14, 40), Date.valueOf(earlyOutDay));
        assertThat(attLateAndEarly.getStatus()).isEqualTo(AttendanceStatus.LATE_AND_EARLY_LEAVE);

        // Ngày waiveEarlyLeave=true: check-out 14:00 -> giữ ON_TIME
        Attendance attWaived = Attendance.builder().user(danangUser).shift(dayShift).status(AttendanceStatus.ON_TIME).build();
        attendanceService.calculateAndSetCheckOutStatus(attWaived, danangUser, waiveEarlyDay.atTime(14, 0), Date.valueOf(waiveEarlyDay));
        assertThat(attWaived.getStatus()).isEqualTo(AttendanceStatus.ON_TIME);
    }

    @Test
    @DisplayName("3. AttendanceService.calculateActualWorkingMinutes: kẹp khung về sớm 15:00, nửa ca sáng 08-12 và bảo vệ ca đêm 22-06")
    void calculateActualWorkingMinutes_clampsOverrideWindowAndProtectsNightShift() {
        LocalDate earlyOutDay = LocalDate.of(2025, 7, 4);
        LocalDate halfDay = LocalDate.of(2025, 7, 10);

        CalendarException exEarlyOut = CalendarException.builder()
                .id(5L).title("Về sớm 15:00").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(earlyOutDay).endDate(earlyOutDay)
                .isWorkingDay(true).countsInNominalWorkdays(true)
                .overrideEndTime(LocalTime.of(15, 0))
                .excusePayRate(BigDecimal.ONE).otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        CalendarException exHalfDay = CalendarException.builder()
                .id(6L).title("Nửa ca sáng").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(halfDay).endDate(halfDay)
                .isWorkingDay(true).countsInNominalWorkdays(true)
                .overrideStartTime(LocalTime.of(8, 0)).overrideEndTime(LocalTime.of(12, 0))
                .excusePayRate(BigDecimal.ONE).otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(exEarlyOut, exHalfDay));

        // Về sớm 15:00 nhưng ở lại 16:30 không có đơn OT -> kẹp đúng 360p (không thành 450p)
        int clamped = attendanceService.calculateActualWorkingMinutes(
                earlyOutDay.atTime(8, 0), earlyOutDay.atTime(16, 30), dayShift, danangUser, Date.valueOf(earlyOutDay));
        assertThat(clamped).isEqualTo(360);

        // Nửa ca sáng 08:00-12:00 -> đúng 240p (không trừ nghỉ trưa)
        int halfWorked = attendanceService.calculateActualWorkingMinutes(
                halfDay.atTime(8, 0), halfDay.atTime(12, 0), dayShift, danangUser, Date.valueOf(halfDay));
        assertThat(halfWorked).isEqualTo(240);

        // Ca đêm 22:00-06:00 gặp ngoại lệ về sớm 15:00 -> bỏ qua override ngày, tính đủ 480p
        int nightWorked = attendanceService.calculateActualWorkingMinutes(
                earlyOutDay.atTime(22, 0), earlyOutDay.plusDays(1).atTime(6, 0), nightShift, danangUser, Date.valueOf(earlyOutDay));
        assertThat(nightWorked).isEqualTo(480);
    }

    @Test
    @DisplayName("4. AttendanceService.isRemoteWithoutGpsAllowed: chỉ miễn GPS cho đúng chi nhánh Đà Nẵng, Hà Nội vẫn bắt buộc GPS")
    void isRemoteWithoutGpsAllowed_respectsBranchScope() {
        LocalDate remoteStormDay = LocalDate.of(2025, 7, 11);
        LocalDate normalDay = LocalDate.of(2025, 7, 1);

        CalendarException danangRemote = CalendarException.builder()
                .id(7L).title("Đà Nẵng làm remote không cần GPS")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .branchId(danangBranch.getId())
                .startDate(remoteStormDay).endDate(remoteStormDay)
                .isWorkingDay(true).countsInNominalWorkdays(true)
                .allowRemoteWithoutGps(true)
                .excusePayRate(BigDecimal.ONE).otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(danangRemote));

        assertThat(attendanceService.isRemoteWithoutGpsAllowed(danangUser, remoteStormDay, dayShift)).isTrue();
        assertThat(attendanceService.isRemoteWithoutGpsAllowed(hanoiUser, remoteStormDay, dayShift)).isFalse();
        assertThat(attendanceService.isRemoteWithoutGpsAllowed(danangUser, normalDay, dayShift)).isFalse();
    }

    @Test
    @DisplayName("5. AttendanceScheduler: không đánh ABSENT vào ngày ngừng việc chi nhánh Đà Nẵng, vẫn đánh ABSENT nhân viên Hà Nội vắng mặt")
    void attendanceScheduler_skipsDanangStopWorkButMarksHanoiAbsent() {
        LocalDate today = LocalDate.now();
        // Đảm bảo kể cả khi chạy test vào cuối tuần, hôm nay vẫn được xem là ngày làm việc chuẩn của Hà Nội
        WorkingDayService alwaysWorkday = new WorkingDayService("1,2,3,4,5,6,7");
        EffectiveDayRuleService ruleService = new EffectiveDayRuleService(calendarExceptionRepository, alwaysWorkday);
        com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator coordinator =
                new com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator(
                        ruleService,
                        userShiftScheduleRepository,
                        org.mockito.Mockito.mock(com.attendance.module.leave.repository.LeaveRequestDayRepository.class),
                        org.mockito.Mockito.mock(com.attendance.module.payroll.repository.EmploymentProfileRepository.class),
                        List.of(
                                new com.attendance.module.leave.service.workday.rule.PublicHolidayRule(),
                                new com.attendance.module.leave.service.workday.rule.StopWorkExcusedRule(),
                                new com.attendance.module.leave.service.workday.rule.AdjustedOffRule(),
                                new com.attendance.module.leave.service.workday.rule.ApprovedLeaveRule(),
                                new com.attendance.module.leave.service.workday.rule.AssignedWorkdayRule(),
                                new com.attendance.module.leave.service.workday.rule.RotatingShiftOffRule(),
                                new com.attendance.module.leave.service.workday.rule.UnscheduledWorkdayRule(),
                                new com.attendance.module.leave.service.workday.rule.WeeklyRestRule()
                        )
                );
        AttendanceScheduler scheduler = new AttendanceScheduler(
                userRepository, attendanceRepository, emailService, userShiftScheduleRepository);
        ReflectionTestUtils.setField(scheduler, "workdayResolutionCoordinator", coordinator);

        CalendarException danangStopWork = CalendarException.builder()
                .id(8L).title("Đà Nẵng ngừng việc bão 70%")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .branchId(danangBranch.getId())
                .startDate(today).endDate(today)
                .isWorkingDay(false).countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70")).otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(danangStopWork));
        when(userRepository.findAll()).thenReturn(List.of(hanoiUser, danangUser));
        when(attendanceRepository.findByDate(Date.valueOf(today))).thenReturn(List.of());
        when(attendanceRepository.findAllActiveCheckInsForCheckOut(any())).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(hanoiUser.getId(), Date.valueOf(today)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(1L).user(hanoiUser).shift(dayShift).scheduleDate(Date.valueOf(today)).build()));
        lenient().when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(danangUser.getId(), Date.valueOf(today)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(2L).user(danangUser).shift(dayShift).scheduleDate(Date.valueOf(today)).build()));

        scheduler.autoCheckDailyAttendance();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Attendance>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(attendanceRepository).saveAll(savedCaptor.capture());

        List<Attendance> savedAbsent = savedCaptor.getValue();
        assertThat(savedAbsent).hasSize(1);
        assertThat(savedAbsent.get(0).getUser().getId()).isEqualTo(hanoiUser.getId());
        assertThat(savedAbsent.get(0).getStatus()).isEqualTo(AttendanceStatus.ABSENT);
    }

    @Test
    @DisplayName("6. AttendanceScheduler: không bỏ qua ROLE_ADMIN / ROLE_EXECUTIVE khi đã có lịch phân ca")
    void attendanceScheduler_marksAdminAndExecutiveWithScheduleAsAbsent() {
        LocalDate targetDay = LocalDate.of(2026, 12, 14);
        User adminUser = User.builder()
                .id(1L).fullName("Phạm Quốc Dũng").email("admin@demo.local")
                .role("ROLE_ADMIN").status(AccountStatus.ACTIVE).build();
        User execUser = User.builder()
                .id(2L).fullName("Giám Đốc").email("exec@demo.local")
                .role("ROLE_EXECUTIVE").status(AccountStatus.ACTIVE).build();
        User unscheduledStaff = User.builder()
                .id(3L).fullName("Không có lịch").email("nostaff@demo.local")
                .role("ROLE_EMPLOYEE").status(AccountStatus.ACTIVE).build();

        AttendanceScheduler scheduler = new AttendanceScheduler(
                userRepository, attendanceRepository, emailService, userShiftScheduleRepository);

        when(userRepository.findAll()).thenReturn(List.of(adminUser, execUser, unscheduledStaff));
        when(attendanceRepository.findByDate(Date.valueOf(targetDay))).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(1L, Date.valueOf(targetDay)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(10L).user(adminUser).shift(dayShift).scheduleDate(Date.valueOf(targetDay)).build()));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(2L, Date.valueOf(targetDay)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(11L).user(execUser).shift(dayShift).scheduleDate(Date.valueOf(targetDay)).build()));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(3L, Date.valueOf(targetDay)))
                .thenReturn(List.of());

        int created = scheduler.reconcileAbsenceForDate(targetDay, false);

        assertThat(created).isEqualTo(2);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Attendance>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(attendanceRepository).saveAll(savedCaptor.capture());
        assertThat(savedCaptor.getValue())
                .extracting(a -> a.getUser().getId(), Attendance::getStatus)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(1L, AttendanceStatus.ABSENT),
                        org.assertj.core.groups.Tuple.tuple(2L, AttendanceStatus.ABSENT)
                );
    }

    @Test
    @DisplayName("7. AttendanceScheduler: chốt toàn bộ các ca quên Check-out quá hạn của cùng 1 nhân viên trong 1 lần quét")
    void attendanceScheduler_closesAllOverdueForgotCheckoutsForSingleUser() {
        LocalDate day1 = LocalDate.now().minusDays(5);
        LocalDate day2 = LocalDate.now().minusDays(2);
        User adminUser = User.builder()
                .id(1L).fullName("Phạm Quốc Dũng").email("admin@demo.local")
                .role("ROLE_ADMIN").status(AccountStatus.ACTIVE).build();

        Attendance open1 = Attendance.builder()
                .id(501L).user(adminUser).shift(dayShift).date(Date.valueOf(day1))
                .checkInTime(java.sql.Timestamp.valueOf(day1.atTime(9, 12)))
                .status(AttendanceStatus.LATE).build();
        Attendance open2 = Attendance.builder()
                .id(502L).user(adminUser).shift(dayShift).date(Date.valueOf(day2))
                .checkInTime(java.sql.Timestamp.valueOf(day2.atTime(10, 12)))
                .status(AttendanceStatus.LATE).build();

        AttendanceScheduler scheduler = new AttendanceScheduler(
                userRepository, attendanceRepository, emailService, userShiftScheduleRepository);

        when(userRepository.findAll()).thenReturn(List.of(adminUser));
        when(attendanceRepository.findAllActiveCheckInsForCheckOut(1L)).thenReturn(List.of(open2, open1));

        int closed = scheduler.sweepOverdueForgotCheckouts(false);

        assertThat(closed).isEqualTo(2);
        assertThat(open1.getStatus()).isEqualTo(AttendanceStatus.FORGOT_CHECKOUT);
        assertThat(open2.getStatus()).isEqualTo(AttendanceStatus.FORGOT_CHECKOUT);
        verify(attendanceRepository).saveAll(List.of(open2, open1));
        verify(emailService, org.mockito.Mockito.never()).sendForgotCheckOutEmail(any(), any(), any());
    }

    @Test
    @DisplayName("8. AttendanceScheduler: tự chuyển bản ghi REJECTED (từ chối remote không chấm lại) sang ABSENT cuối ngày")
    void attendanceScheduler_convertsRejectedRemoteRecordToAbsent() {
        LocalDate targetDay = LocalDate.of(2026, 12, 20);
        User staff = User.builder()
                .id(9L).fullName("Nhân viên Remote").email("remote@demo.local")
                .role("ROLE_EMPLOYEE").status(AccountStatus.ACTIVE).build();
        Attendance rejectedRec = Attendance.builder()
                .id(777L).user(staff).shift(dayShift).date(Date.valueOf(targetDay))
                .status(AttendanceStatus.REJECTED).note("Từ chối remote").build();

        AttendanceScheduler scheduler = new AttendanceScheduler(
                userRepository, attendanceRepository, emailService, userShiftScheduleRepository);

        when(userRepository.findAll()).thenReturn(List.of(staff));
        when(attendanceRepository.findByDate(Date.valueOf(targetDay))).thenReturn(List.of(rejectedRec));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(9L, Date.valueOf(targetDay)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(20L).user(staff).shift(dayShift).scheduleDate(Date.valueOf(targetDay)).build()));

        int updated = scheduler.reconcileAbsenceForDate(targetDay, false);

        assertThat(updated).isEqualTo(1);
        assertThat(rejectedRec.getStatus()).isEqualTo(AttendanceStatus.ABSENT);
        assertThat(rejectedRec.getWorkedMinutes()).isEqualTo(0);
        verify(attendanceRepository).saveAll(List.of(rejectedRec));
    }
}
