package com.attendance.module.attendance.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.EmploymentStatus;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetDailyLine;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetDailyLineRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.leave.service.OvertimeSnapshotService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EffectiveDayRuleTimesheetTest {

    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private ContractSalaryVersionRepository salaryVersionRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private CalendarExceptionRepository calendarExceptionRepository;
    @Mock private WorkingDayService workingDayService;
    @Mock private AttendanceService attendanceService;
    @Mock private OvertimeSnapshotService overtimeSnapshotService;
    @Mock private TimesheetDailyLineRepository dailyRepository;
    @Mock private TimesheetLineRepository lineRepository;
    @Mock private JdbcTemplate jdbc;

    private EffectiveDayRuleService effectiveDayRuleService;
    private OvertimePolicyService overtimePolicyService;
    private DailyTimesheetSnapshotService snapshotService;
    private TimesheetDraftService draftService;

    private Shift officeShift;
    private Branch hanoiBranch;
    private Branch danangBranch;
    private Department engDept;

    @BeforeEach
    void setUp() {
        effectiveDayRuleService = new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);
        overtimePolicyService = new OvertimePolicyService(jdbc, calendarExceptionRepository, workingDayService);
        ReflectionTestUtils.setField(overtimePolicyService, "effectiveDayRuleService", effectiveDayRuleService);

        snapshotService = new DailyTimesheetSnapshotService(
                employmentProfileRepository,
                salaryVersionRepository,
                userRepository,
                scheduleRepository,
                attendanceRepository,
                employeeRequestRepository,
                calendarExceptionRepository,
                workingDayService,
                attendanceService,
                overtimePolicyService,
                overtimeSnapshotService,
                effectiveDayRuleService,
                dailyRepository,
                lineRepository,
                jdbc
        );

        draftService = new TimesheetDraftService(
                scheduleRepository,
                attendanceRepository,
                userRepository,
                employmentProfileRepository,
                calendarExceptionRepository,
                workingDayService,
                effectiveDayRuleService
        );
        ReflectionTestUtils.setField(draftService, "employeeRequestRepository", employeeRequestRepository);

        officeShift = Shift.builder()
                .id(1L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 0))
                .breakDurationMinutes(60)
                .isOvernight(false)
                .status(AccountStatus.ACTIVE)
                .build();

        hanoiBranch = Branch.builder().id(1L).branchName("Hà Nội").build();
        danangBranch = Branch.builder().id(2L).branchName("Đà Nẵng").build();
        engDept = Department.builder().id(10L).departmentName("Kỹ thuật").build();

        // Standard Mon-Fri working week
        lenient().when(workingDayService.isWorkingDay(any(LocalDate.class))).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(0);
            return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY;
        });
        lenient().when(dailyRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(lineRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(salaryVersionRepository.findAll()).thenReturn(List.of());
        lenient().when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of());
        lenient().when(employeeRequestRepository.findByRequestTypeAndStatusAndStartDateBetween(any(), any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(overtimeSnapshotService.capture(any(), any(), any(), any())).thenReturn(List.of());
        lenient().when(calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(any())).thenReturn(List.of());
        lenient().when(attendanceService.calculateApprovedOvertimeMinutes(any(), any(), any(), any(), any())).thenReturn(0);
    }

    @Test
    @DisplayName("Ngày về sớm 15:00 nguyên lương (excusePayRate=1.0): làm đủ 08-15 -> paid=8h, early=0; đi muộn 30p -> paid=7.5h; ABSENT -> paid=0")
    void earlyDismissal15h_fullPayLateAndAbsent() {
        YearMonth ym = YearMonth.of(2025, 7); // 23 ngày T2-T6
        LocalDate specialDay = LocalDate.of(2025, 7, 10); // Thứ 5

        User onTimeUser = User.builder().id(101L).fullName("NV Đúng giờ").branch(hanoiBranch).departmentEntity(engDept).build();
        User lateUser = User.builder().id(102L).fullName("NV Đi muộn").branch(hanoiBranch).departmentEntity(engDept).build();
        User absentUser = User.builder().id(103L).fullName("NV Vắng mặt").branch(hanoiBranch).departmentEntity(engDept).build();

        CalendarException earlyLeaveEx = CalendarException.builder()
                .id(501L)
                .title("Về sớm 15:00 chuẩn bị lễ")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(specialDay)
                .endDate(specialDay)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .overrideEndTime(LocalTime.of(15, 0))
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(earlyLeaveEx));
        when(userRepository.findAll()).thenReturn(List.of(onTimeUser, lateUser, absentUser));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(
                activeProfile(1L, onTimeUser.getId()),
                activeProfile(2L, lateUser.getId()),
                activeProfile(3L, absentUser.getId())
        ));

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long schedId = 1;
        long attId = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            schedules.add(schedule(schedId++, onTimeUser, officeShift, d));
            schedules.add(schedule(schedId++, lateUser, officeShift, d));
            schedules.add(schedule(schedId++, absentUser, officeShift, d));

            if (d.equals(specialDay)) {
                attendances.add(workedAttendance(attId++, onTimeUser, officeShift, d,
                        LocalTime.of(8, 0), LocalTime.of(15, 0), 360));
                attendances.add(workedAttendance(attId++, lateUser, officeShift, d,
                        LocalTime.of(8, 30), LocalTime.of(15, 0), 330));
                attendances.add(Attendance.builder()
                        .id(attId++).user(absentUser).shift(officeShift).date(Date.valueOf(d))
                        .status(AttendanceStatus.ABSENT).build());
            } else {
                attendances.add(workedAttendance(attId++, onTimeUser, officeShift, d,
                        LocalTime.of(8, 0), LocalTime.of(17, 0), 480));
                attendances.add(workedAttendance(attId++, lateUser, officeShift, d,
                        LocalTime.of(8, 0), LocalTime.of(17, 0), 480));
                attendances.add(workedAttendance(attId++, absentUser, officeShift, d,
                        LocalTime.of(8, 0), LocalTime.of(17, 0), 480));
            }
        }

        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenAnswer(inv -> {
            LocalDateTime in = inv.getArgument(0);
            LocalDateTime out = inv.getArgument(1);
            Shift s = inv.getArgument(2);
            User u = inv.getArgument(3);
            Date workDate = inv.getArgument(4);
            EffectiveDayRuleService.EffectiveDayRule rule = effectiveDayRuleService.resolve(u, workDate.toLocalDate(), s);
            return effectiveDayRuleService.calculateRegularWorkedMinutes(workDate.toLocalDate(), in, out, s, rule);
        });

        snapshotService.snapshot(10L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());

        TimesheetDailyLine onTimeRow = findRow(dailyCaptor.getValue(), onTimeUser.getId(), specialDay);
        assertThat(onTimeRow.getStandardHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(onTimeRow.getPaidHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(onTimeRow.getEarlyMinutes()).isZero();
        assertThat(onTimeRow.getLateMinutes()).isZero();

        TimesheetDailyLine lateRow = findRow(dailyCaptor.getValue(), lateUser.getId(), specialDay);
        assertThat(lateRow.getStandardHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(lateRow.getPaidHours()).isEqualByComparingTo(new BigDecimal("7.50"));
        assertThat(lateRow.getLateMinutes()).isEqualTo(30);
        assertThat(lateRow.getEarlyMinutes()).isZero();

        TimesheetDailyLine absentRow = findRow(dailyCaptor.getValue(), absentUser.getId(), specialDay);
        assertThat(absentRow.getStandardHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(absentRow.getPaidHours()).isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(absentRow.getSourceStatus()).isEqualTo("ABSENT");
    }

    @Test
    @DisplayName("Nghỉ ngừng việc hưởng 70% (isWorkingDay=false, countsInNominalWorkdays=true, excusePayRate=0.70): không chấm công vẫn standard=8h, paid=5.6h")
    void stopWork70Percent_noAttendanceRequired() {
        YearMonth ym = YearMonth.of(2025, 7);
        LocalDate stormDay = LocalDate.of(2025, 7, 16); // Thứ 4

        User danangUser = User.builder().id(201L).fullName("NV Đà Nẵng").branch(danangBranch).departmentEntity(engDept).build();

        CalendarException stormEx = CalendarException.builder()
                .id(601L)
                .title("Ngừng việc bão số 3")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .branchId(danangBranch.getId())
                .startDate(stormDay)
                .endDate(stormDay)
                .isWorkingDay(false)
                .countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70"))
                .otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(stormEx));
        when(userRepository.findAll()).thenReturn(List.of(danangUser));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(activeProfile(10L, danangUser.getId())));

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long schedId = 1;
        long attId = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            schedules.add(schedule(schedId++, danangUser, officeShift, d));
            if (!d.equals(stormDay)) {
                attendances.add(workedAttendance(attId++, danangUser, officeShift, d,
                        LocalTime.of(8, 0), LocalTime.of(17, 0), 480));
            }
            // Không tạo bất kỳ bản ghi Attendance nào cho stormDay!
        }

        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenReturn(480);

        snapshotService.snapshot(20L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());

        TimesheetDailyLine stormRow = findRow(dailyCaptor.getValue(), danangUser.getId(), stormDay);
        assertThat(stormRow.getStandardHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(stormRow.getPaidHours()).isEqualByComparingTo(new BigDecimal("5.60"));
        assertThat(stormRow.getUnpaidHours()).isEqualByComparingTo(new BigDecimal("2.40"));
        assertThat(stormRow.getLateMinutes()).isZero();
        assertThat(stormRow.getEarlyMinutes()).isZero();
        assertThat(stormRow.getSourceStatus()).isEqualTo("EXCUSED_STOP_WORK");

        // Kiểm chứng đồng bộ trên TimesheetDraftService preview
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), any())).thenReturn(attendances);
        TimesheetPeriod period = TimesheetPeriod.builder().id(20L).month(ym.getMonthValue()).year(ym.getYear()).currentRevision(1).build();
        TimesheetDepartmentDraftDTO draft = draftService.preview(period, engDept.getId());
        TimesheetDepartmentDraftDTO.DailyLine draftStormLine = draft.dailyLines().stream()
                .filter(l -> l.userId().equals(danangUser.getId()) && l.workDate().equals(stormDay))
                .findFirst()
                .orElseThrow();
        assertThat(draftStormLine.scheduledHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(draftStormLine.recordedHours()).isEqualByComparingTo(new BigDecimal("5.60"));
        assertThat(draftStormLine.unresolvedShifts()).isZero();
        assertThat(draftStormLine.notes()).anyMatch(n -> n.contains("Nghỉ ngừng việc (hưởng 70%)"));
    }

    @Test
    @DisplayName("nominalWorkdays riêng theo chi nhánh: Đà Nẵng 22 ngày vs Hà Nội 23 ngày trong cùng tháng")
    void nominalWorkdays_distinctPerBranch() {
        YearMonth ym = YearMonth.of(2025, 7); // 23 ngày T2-T6
        LocalDate danangHoliday = LocalDate.of(2025, 7, 15); // Thứ 3

        User hanoiUser = User.builder().id(301L).fullName("NV Hà Nội").branch(hanoiBranch).departmentEntity(engDept).build();
        User danangUser = User.builder().id(302L).fullName("NV Đà Nẵng").branch(danangBranch).departmentEntity(engDept).build();

        CalendarException danangOnlyHoliday = CalendarException.builder()
                .id(701L)
                .title("Nghỉ lễ riêng chi nhánh Đà Nẵng")
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .branchId(danangBranch.getId())
                .startDate(danangHoliday)
                .endDate(danangHoliday)
                .isWorkingDay(false)
                .countsInNominalWorkdays(false)
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("HOLIDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(danangOnlyHoliday));
        when(userRepository.findAll()).thenReturn(List.of(hanoiUser, danangUser));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(
                activeProfile(31L, hanoiUser.getId()),
                activeProfile(32L, danangUser.getId())
        ));

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long schedId = 1;
        long attId = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            schedules.add(schedule(schedId++, hanoiUser, officeShift, d));
            attendances.add(workedAttendance(attId++, hanoiUser, officeShift, d,
                    LocalTime.of(8, 0), LocalTime.of(17, 0), 480));

            schedules.add(schedule(schedId++, danangUser, officeShift, d));
            if (!d.equals(danangHoliday)) {
                attendances.add(workedAttendance(attId++, danangUser, officeShift, d,
                        LocalTime.of(8, 0), LocalTime.of(17, 0), 480));
            }
        }

        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenReturn(480);

        snapshotService.snapshot(30L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetLine>> lineCaptor = ArgumentCaptor.forClass(List.class);
        verify(lineRepository).saveAll(lineCaptor.capture());

        TimesheetLine hanoiLine = lineCaptor.getValue().stream()
                .filter(l -> l.getUserId().equals(hanoiUser.getId())).findFirst().orElseThrow();
        TimesheetLine danangLine = lineCaptor.getValue().stream()
                .filter(l -> l.getUserId().equals(danangUser.getId())).findFirst().orElseThrow();

        assertThat(hanoiLine.getNominalWorkdays()).isEqualTo(23);
        assertThat(danangLine.getNominalWorkdays()).isEqualTo(22);

        // Kiểm chứng OvertimePolicyService overload theo phạm vi chi nhánh
        assertThat(overtimePolicyService.dayType(hanoiUser, danangHoliday)).isEqualTo("WORKDAY");
        assertThat(overtimePolicyService.dayType(danangUser, danangHoliday)).isEqualTo("HOLIDAY");
    }

    @Test
    @DisplayName("Provenance hash (calendarSnapshotSha256) thay đổi khi đổi overrideEndTime hoặc excusePayRate")
    void provenanceHash_changesWhenOverrideEndTimeOrExcusePayRateChanges() {
        YearMonth ym = YearMonth.of(2025, 7);
        LocalDate targetDay = LocalDate.of(2025, 7, 10);

        User user = User.builder().id(401L).fullName("NV Provenance").branch(hanoiBranch).departmentEntity(engDept).build();

        String hashBase = captureCalendarHashForRule(ym, targetDay, user, LocalTime.of(15, 0), new BigDecimal("1.00"));
        String hashChangedEnd = captureCalendarHashForRule(ym, targetDay, user, LocalTime.of(16, 0), new BigDecimal("1.00"));
        String hashChangedPayRate = captureCalendarHashForRule(ym, targetDay, user, LocalTime.of(15, 0), new BigDecimal("0.70"));

        assertThat(hashBase).isNotBlank();
        assertThat(hashBase).isNotEqualTo(hashChangedEnd);
        assertThat(hashBase).isNotEqualTo(hashChangedPayRate);
        assertThat(hashChangedEnd).isNotEqualTo(hashChangedPayRate);
    }

    private String captureCalendarHashForRule(YearMonth ym, LocalDate targetDay, User user,
                                              LocalTime overrideEnd, BigDecimal excusePayRate) {
        CalendarException ex = CalendarException.builder()
                .id(801L)
                .title("Ngoại lệ thử provenance")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(targetDay)
                .endDate(targetDay)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .overrideEndTime(overrideEnd)
                .excusePayRate(excusePayRate)
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(ex));
        when(userRepository.findAll()).thenReturn(List.of(user));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(activeProfile(41L, user.getId())));

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long schedId = 1;
        long attId = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            schedules.add(schedule(schedId++, user, officeShift, d));
            LocalTime outTime = d.equals(targetDay) ? overrideEnd : LocalTime.of(17, 0);
            EffectiveDayRuleService.EffectiveDayRule rule = effectiveDayRuleService.resolve(user, d, officeShift);
            int worked = effectiveDayRuleService.calculateRegularWorkedMinutes(
                    d, d.atTime(8, 0), d.atTime(outTime), officeShift, rule);
            attendances.add(workedAttendance(attId++, user, officeShift, d, LocalTime.of(8, 0), outTime, worked));
        }

        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        doAnswer(inv -> {
            LocalDateTime in = inv.getArgument(0);
            LocalDateTime out = inv.getArgument(1);
            Shift s = inv.getArgument(2);
            User u = inv.getArgument(3);
            Date workDate = inv.getArgument(4);
            EffectiveDayRuleService.EffectiveDayRule rule = effectiveDayRuleService.resolve(u, workDate.toLocalDate(), s);
            return effectiveDayRuleService.calculateRegularWorkedMinutes(workDate.toLocalDate(), in, out, s, rule);
        }).when(attendanceService).calculateActualWorkingMinutes(any(), any(), any(), any(), any());

        List<TimesheetDailyLine> captured = new ArrayList<>();
        doAnswer(inv -> {
            captured.addAll(inv.getArgument(0));
            return inv.getArgument(0);
        }).when(dailyRepository).saveAll(any());

        snapshotService.snapshot(40L, 1, ym.getMonthValue(), ym.getYear());
        return findRow(captured, user.getId(), targetDay).getCalendarSnapshotSha256();
    }

    private EmploymentProfile activeProfile(Long id, Long userId) {
        return EmploymentProfile.builder()
                .id(id)
                .userId(userId)
                .employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(LocalDate.of(2025, 1, 1))
                .build();
    }

    private UserShiftSchedule schedule(Long id, User user, Shift shift, LocalDate date) {
        return UserShiftSchedule.builder()
                .id(id)
                .user(user)
                .shift(shift)
                .scheduleDate(Date.valueOf(date))
                .build();
    }

    private Attendance workedAttendance(Long id, User user, Shift shift, LocalDate date,
                                        LocalTime inTime, LocalTime outTime, int workedMinutes) {
        return Attendance.builder()
                .id(id)
                .user(user)
                .shift(shift)
                .date(Date.valueOf(date))
                .checkInTime(Timestamp.valueOf(date.atTime(inTime)))
                .checkOutTime(Timestamp.valueOf(date.atTime(outTime)))
                .workedMinutes(workedMinutes)
                .overtimeMinutes(0)
                .status(AttendanceStatus.ON_TIME)
                .build();
    }

    private TimesheetDailyLine findRow(List<TimesheetDailyLine> rows, Long userId, LocalDate date) {
        return rows.stream()
                .filter(r -> r.getUserId().equals(userId) && r.getWorkDate().equals(date))
                .findFirst()
                .orElseThrow();
    }
}
