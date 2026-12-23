package com.attendance.module.leave.service.workday;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.WorkScheduleMode;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.schedule.service.DefaultShiftScheduleService;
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
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkdayResolutionCoordinatorTest {

    @Mock
    private CalendarExceptionRepository calendarExceptionRepository;
    @Mock
    private UserShiftScheduleRepository userShiftScheduleRepository;
    @Mock
    private LeaveRequestDayRepository leaveRequestDayRepository;
    @Mock
    private EmploymentProfileRepository employmentProfileRepository;

    private WorkdayResolutionCoordinator coordinator;
    private Shift officeShift;

    @BeforeEach
    void setUp() {
        WorkingDayService workingDayService = new WorkingDayService("1,2,3,4,5");
        EffectiveDayRuleService effectiveDayRuleService =
                new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);
        coordinator = new WorkdayResolutionCoordinator(
                effectiveDayRuleService,
                userShiftScheduleRepository,
                leaveRequestDayRepository,
                employmentProfileRepository,
                WorkdayResolutionCoordinator.defaultRules()
        );
        officeShift = Shift.builder()
                .id(1L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 0))
                .isOvernight(false)
                .build();
    }

    private User buildUser(Long id, Long branchId) {
        return User.builder()
                .id(id)
                .fullName("Nhân viên " + id)
                .branch(Branch.builder().id(branchId).branchName("CN-" + branchId).build())
                .departmentEntity(Department.builder().id(10L).departmentName("Phòng KT").build())
                .build();
    }

    @Test
    @DisplayName("Khối STANDARD_FIXED: ngày làm việc bị thiếu ca là UNSCHEDULED_WORKDAY (isDayOff=false), KHÔNG bị đánh tráo thành Nghỉ xoay ca")
    void standardFixedMissingShiftIsUnscheduledWorkdayNotDayOff() {
        User officeUser = buildUser(1L, 1L);
        LocalDate mon = LocalDate.of(2026, 12, 21);
        LocalDate tue = LocalDate.of(2026, 12, 22); // cố tình thiếu ca

        when(employmentProfileRepository.findByUserId(1L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(1L).workScheduleMode(WorkScheduleMode.STANDARD_FIXED).build()));
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(1L, mon, tue)).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(1L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(100L).user(officeUser).shift(officeShift).scheduleDate(Date.valueOf(mon)).build()));

        List<ResolvedWorkday> days = coordinator.resolveRange(officeUser, mon, tue);
        assertThat(days).hasSize(2);

        assertThat(days.get(0).dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(days.get(0).isDayOff()).isFalse();

        assertThat(days.get(1).dayState()).isEqualTo(DayState.UNSCHEDULED_WORKDAY);
        assertThat(days.get(1).isDayOff()).isFalse();
        assertThat(days.get(1).isWorkingDay()).isTrue();
        assertThat(days.get(1).displayLabel()).contains("chưa phân ca");
    }

    @Test
    @DisplayName("Khối ROTATING_ROSTER: ngày không có ca trong kỳ đã phát hành lịch là ROTATING_SHIFT_OFF (isDayOff=true)")
    void rotatingRosterUnassignedDayInPublishedPeriodIsRotatingShiftOff() {
        User guardUser = buildUser(2L, 1L);
        LocalDate mon = LocalDate.of(2026, 12, 21);
        LocalDate tue = LocalDate.of(2026, 12, 22);

        when(employmentProfileRepository.findByUserId(2L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(2L).workScheduleMode(WorkScheduleMode.ROTATING_ROSTER).build()));
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(2L, mon, tue)).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(2L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(101L).user(guardUser).shift(officeShift).scheduleDate(Date.valueOf(mon)).build()));

        List<ResolvedWorkday> days = coordinator.resolveRange(guardUser, mon, tue);
        assertThat(days.get(0).dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(days.get(1).dayState()).isEqualTo(DayState.ROTATING_SHIFT_OFF);
        assertThat(days.get(1).isDayOff()).isTrue();
        assertThat(days.get(1).displayLabel()).isEqualTo("Nghỉ theo lịch ca xoay");
    }

    @Test
    @DisplayName("Phủ đủ các mắt xích Chain of Responsibility: PUBLIC_HOLIDAY, STOP_WORK_EXCUSED, ADJUSTED_OFF (LIFO), APPROVED_LEAVE, WEEKLY_REST")
    void resolvesFullChainAcrossAllDayStatesWithLifoStack() {
        User user = buildUser(3L, 1L);
        LocalDate start = LocalDate.of(2026, 12, 21); // T2: Holiday
        LocalDate tue = LocalDate.of(2026, 12, 22);   // T3: StopWork 70%
        LocalDate wed = LocalDate.of(2026, 12, 23);   // T4: Approved Leave
        LocalDate sat = LocalDate.of(2026, 12, 26);   // T7: Old Branch Work (id=9) bị đè bởi Company Cancel (id=11)
        LocalDate sun = LocalDate.of(2026, 12, 27);   // CN: Weekly Rest

        CalendarException holiday = CalendarException.builder()
                .id(1L).title("Nghỉ lễ").dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(start).endDate(start).isWorkingDay(false).countsInNominalWorkdays(false)
                .otDayType("HOLIDAY").status(AccountStatus.ACTIVE).build();
        CalendarException storm = CalendarException.builder()
                .id(2L).title("Ngừng việc bão").dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(tue).endDate(tue).isWorkingDay(false).countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70")).otDayType("REST_DAY").status(AccountStatus.ACTIVE).build();
        CalendarException oldBranchWork = CalendarException.builder()
                .id(9L).sourcePolicyId(12L).title("Đi làm T7").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(sat).endDate(sat).branchId(1L).isWorkingDay(true).countsInNominalWorkdays(true)
                .otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();
        CalendarException newerCancel = CalendarException.builder()
                .id(11L).sourcePolicyId(13L).title("Hủy lịch làm T7").dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(sat).endDate(sat).branchId(null).isWorkingDay(false).countsInNominalWorkdays(false)
                .otDayType("REST_DAY").status(AccountStatus.ACTIVE).build();

        when(employmentProfileRepository.findByUserId(3L)).thenReturn(Optional.empty()); // mặc định STANDARD_FIXED
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(holiday, storm, oldBranchWork, newerCancel));
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(3L, start, sun)).thenReturn(List.of(wed));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(3L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(200L).user(user).shift(officeShift).scheduleDate(Date.valueOf(sat)).build()));

        List<ResolvedWorkday> week = coordinator.resolveRange(user, start, sun);
        assertThat(week).hasSize(7);
        assertThat(week.get(0).dayState()).isEqualTo(DayState.PUBLIC_HOLIDAY);
        assertThat(week.get(1).dayState()).isEqualTo(DayState.STOP_WORK_EXCUSED);
        assertThat(week.get(1).displayLabel()).isEqualTo("Ngừng việc hưởng 70% lương");
        assertThat(week.get(2).dayState()).isEqualTo(DayState.APPROVED_LEAVE);
        assertThat(week.get(5).dayState()).isEqualTo(DayState.ADJUSTED_OFF);
        assertThat(week.get(5).isDayOff()).isTrue();
        assertThat(week.get(5).ruleTitle()).isEqualTo("Hủy lịch làm T7");
        assertThat(week.get(5).overriddenRules()).containsExactly("Đi làm T7 (Đi làm)");
        assertThat(week.get(6).dayState()).isEqualTo(DayState.WEEKLY_REST);
    }

    @Test
    @DisplayName("Khối ROTATING_ROSTER khi kỳ CHƯA phát hành lịch ca (hasRosterInPeriod=false): ngày thường là UNSCHEDULED_WORKDAY, KHÔNG biến thành nghỉ xoay ca")
    void rotatingRosterUnpublishedPeriodIsUnscheduledWorkdayNotDayOff() {
        User guardUser = buildUser(4L, 1L);
        LocalDate mon = LocalDate.of(2026, 12, 21);
        LocalDate tue = LocalDate.of(2026, 12, 22);

        when(employmentProfileRepository.findByUserId(4L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(4L).workScheduleMode(WorkScheduleMode.ROTATING_ROSTER).build()));
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(4L, mon, tue)).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(4L), any(Date.class), any(Date.class)))
                .thenReturn(List.of());

        List<ResolvedWorkday> days = coordinator.resolveRange(guardUser, mon, tue);
        assertThat(days).allSatisfy(d -> {
            assertThat(d.dayState()).isEqualTo(DayState.UNSCHEDULED_WORKDAY);
            assertThat(d.isDayOff()).isFalse();
        });
    }

    @Test
    @DisplayName("Pop Stack LIFO: khi tầng trên cùng (#13) bị INACTIVE -> tự động lộ lại tầng bên dưới (#12)")
    void lifoPopRevealsUnderlyingLayerWhenTopExceptionIsDeactivated() {
        User user = buildUser(5L, 1L);
        LocalDate sat = LocalDate.of(2026, 12, 26);

        CalendarException lowerLayer = CalendarException.builder()
                .id(9L).sourcePolicyId(12L).title("Mở làm việc Thứ 7").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(sat).endDate(sat).branchId(1L).isWorkingDay(true).countsInNominalWorkdays(true)
                .otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();
        CalendarException poppedTop = CalendarException.builder()
                .id(11L).sourcePolicyId(13L).title("Hủy lịch làm T7").dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(sat).endDate(sat).branchId(null).isWorkingDay(false).countsInNominalWorkdays(false)
                .otDayType("REST_DAY").status(AccountStatus.INACTIVE).build();

        when(employmentProfileRepository.findByUserId(5L)).thenReturn(Optional.empty());
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(lowerLayer, poppedTop));
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(5L, sat, sat)).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(5L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(201L).user(user).shift(officeShift).scheduleDate(Date.valueOf(sat)).build()));

        ResolvedWorkday day = coordinator.resolveDay(user, sat);
        assertThat(day.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(day.isDayOff()).isFalse();
        assertThat(day.rule().exceptionId()).isEqualTo(9L);
        assertThat(day.ruleTitle()).isEqualTo("Mở làm việc Thứ 7");
    }

    @Test
    @DisplayName("Toàn công ty đẩy trước -> Đà Nẵng nghỉ bão đẩy sau: Đà Nẵng nghỉ bão 70%, Hà Nội rơi xuống tầng dưới vẫn đi làm")
    void companyWideBeforeBranchOverrideLeavesOtherBranchesOnCompanyRule() {
        User hanoiUser = buildUser(6L, 1L);
        User danangUser = buildUser(7L, 2L);
        LocalDate sat = LocalDate.of(2026, 12, 26);

        CalendarException companyWork = CalendarException.builder()
                .id(30L).sourcePolicyId(30L).title("Toàn công ty làm Thứ 7").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(sat).endDate(sat).branchId(null).isWorkingDay(true).countsInNominalWorkdays(true)
                .otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();
        CalendarException danangStorm = CalendarException.builder()
                .id(31L).sourcePolicyId(31L).title("Đà Nẵng nghỉ bão").dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(sat).endDate(sat).branchId(2L).isWorkingDay(false).countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70")).otDayType("REST_DAY").status(AccountStatus.ACTIVE).build();

        when(employmentProfileRepository.findByUserId(any())).thenReturn(Optional.empty());
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(companyWork, danangStorm));
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(any(), eq(sat), eq(sat))).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(6L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(301L).user(hanoiUser).shift(officeShift).scheduleDate(Date.valueOf(sat)).build()));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(7L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(302L).user(danangUser).shift(officeShift).scheduleDate(Date.valueOf(sat)).build()));

        ResolvedWorkday hn = coordinator.resolveDay(hanoiUser, sat);
        assertThat(hn.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(hn.isDayOff()).isFalse();
        assertThat(hn.rule().exceptionId()).isEqualTo(30L);

        ResolvedWorkday dn = coordinator.resolveDay(danangUser, sat);
        assertThat(dn.dayState()).isEqualTo(DayState.STOP_WORK_EXCUSED);
        assertThat(dn.isDayOff()).isTrue();
        assertThat(dn.rule().exceptionId()).isEqualTo(31L);
        assertThat(dn.rule().excusePayRate()).isEqualByComparingTo("0.70");
    }

    @Test
    @DisplayName("Cùng 1 Thông báo (sourcePolicyId): phạm vi hẹp (Ca > Phòng > Chi nhánh > Toàn công ty) thắng bất kể thứ tự ID")
    void samePolicyBatchUsesSpecificityRegardlessOfIdOrder() {
        ExceptionStackResolver resolver = new ExceptionStackResolver();
        LocalDate d = LocalDate.of(2026, 12, 26);

        CalendarException shiftRule = CalendarException.builder()
                .id(50L).sourcePolicyId(99L).branchId(1L).departmentId(10L).shiftId(1L)
                .startDate(d).endDate(d).isWorkingDay(true).status(AccountStatus.ACTIVE).build();
        CalendarException deptRule = CalendarException.builder()
                .id(51L).sourcePolicyId(99L).branchId(1L).departmentId(10L).shiftId(null)
                .startDate(d).endDate(d).isWorkingDay(false).status(AccountStatus.ACTIVE).build();
        CalendarException companyRule = CalendarException.builder()
                .id(52L).sourcePolicyId(99L).branchId(null).departmentId(null).shiftId(null)
                .startDate(d).endDate(d).isWorkingDay(false).status(AccountStatus.ACTIVE).build();

        assertThat(resolver.resolveTop(List.of(shiftRule, deptRule, companyRule), d, 1L, 10L, 1L).getId()).isEqualTo(50L);
        assertThat(resolver.resolveTop(List.of(shiftRule, deptRule, companyRule), d, 1L, 10L, 2L).getId()).isEqualTo(51L);
        assertThat(resolver.resolveTop(List.of(shiftRule, deptRule, companyRule), d, 2L, 20L, 1L).getId()).isEqualTo(52L);
    }

    @Test
    @DisplayName("Thứ tự ưu tiên Chain: PUBLIC_HOLIDAY / STOP_WORK_EXCUSED / ADJUSTED_OFF thắng ApprovedLeaveRule khi trùng ngày")
    void stackDayOffAndStopWorkTakePrecedenceOverApprovedLeave() {
        User user = buildUser(8L, 1L);
        LocalDate d1 = LocalDate.of(2026, 12, 21);
        LocalDate d2 = LocalDate.of(2026, 12, 22);

        CalendarException holiday = CalendarException.builder()
                .id(60L).title("Lễ công ty").dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(d1).endDate(d1).isWorkingDay(false).countsInNominalWorkdays(false)
                .otDayType("HOLIDAY").status(AccountStatus.ACTIVE).build();
        CalendarException storm = CalendarException.builder()
                .id(61L).title("Ngừng việc bão").dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(d2).endDate(d2).isWorkingDay(false).countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70")).otDayType("REST_DAY").status(AccountStatus.ACTIVE).build();

        when(employmentProfileRepository.findByUserId(8L)).thenReturn(Optional.empty());
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(holiday, storm));
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(8L, d1, d2)).thenReturn(List.of(d1, d2));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(8L), any(Date.class), any(Date.class)))
                .thenReturn(List.of());

        List<ResolvedWorkday> days = coordinator.resolveRange(user, d1, d2);
        assertThat(days.get(0).dayState()).isEqualTo(DayState.PUBLIC_HOLIDAY);
        assertThat(days.get(1).dayState()).isEqualTo(DayState.STOP_WORK_EXCUSED);
    }

    @Test
    @DisplayName("Ngày làm điều chỉnh (1 buổi sáng 08:00-12:00 + miễn GPS + miễn đi muộn): trả đúng giờ hiệu lực, note đầy đủ và KHÔNG ép nhãn Đi làm bù")
    void adjustedWorkdayWithTimeOverrideAndWaiversProducesAccurateNoteAndEffectiveTimes() {
        User user = buildUser(9L, 1L);
        LocalDate sat = LocalDate.of(2026, 12, 26);

        CalendarException halfDaySat = CalendarException.builder()
                .id(70L).title("Làm 1 buổi sáng Thứ 7").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(sat).endDate(sat).isWorkingDay(true).countsInNominalWorkdays(true)
                .overrideStartTime(LocalTime.of(8, 0)).overrideEndTime(LocalTime.of(12, 0))
                .allowRemoteWithoutGps(true).waiveLate(true).waiveEarlyLeave(false)
                .otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();

        when(employmentProfileRepository.findByUserId(9L)).thenReturn(Optional.empty());
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(halfDaySat));
        when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(9L, sat, sat)).thenReturn(List.of());
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(9L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(401L).user(user).shift(officeShift).scheduleDate(Date.valueOf(sat)).build()));

        ResolvedWorkday day = coordinator.resolveDay(user, sat);
        assertThat(day.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(day.displayLabel()).isEqualTo("Ngày làm việc điều chỉnh");
        assertThat(day.displayLabel()).doesNotContain("làm bù");
        assertThat(day.rule().effectiveStart()).isEqualTo(LocalTime.of(8, 0));
        assertThat(day.rule().effectiveEnd()).isEqualTo(LocalTime.of(12, 0));
        assertThat(day.note()).contains("Làm 1 buổi sáng Thứ 7", "08:00 - 12:00", "không cần GPS", "Miễn phạt đi muộn");
    }

    @Test
    @DisplayName("DefaultShiftScheduleService: mở làm Thứ 7 riêng Đà Nẵng -> chỉ bù ca cho STANDARD_FIXED Đà Nẵng, bỏ qua ROTATING_ROSTER và bỏ qua Hà Nội")
    void defaultShiftScheduleServiceSkipsRotatingRosterAndRespectsBranchScopedRule() {
        User danangFixed = buildUser(10L, 2L);
        User danangRotating = buildUser(11L, 2L);
        User hanoiFixed = buildUser(12L, 1L);
        LocalDate sat = LocalDate.of(2026, 12, 26);

        CalendarException danangSatWork = CalendarException.builder()
                .id(80L).title("Đà Nẵng làm Thứ 7").dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(sat).endDate(sat).branchId(2L).isWorkingDay(true).countsInNominalWorkdays(true)
                .otDayType("WORKDAY").status(AccountStatus.ACTIVE).build();
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(danangSatWork));

        UserRepository userRepo = mock(UserRepository.class);
        ShiftRepository shiftRepo = mock(ShiftRepository.class);
        when(userRepo.findAll()).thenReturn(List.of(danangFixed, danangRotating, hanoiFixed));
        when(shiftRepo.findByShiftCode(DefaultShiftScheduleService.DEFAULT_SHIFT_CODE)).thenReturn(Optional.of(officeShift));
        when(employmentProfileRepository.findByUserId(10L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(10L).startDate(LocalDate.of(2026, 1, 1)).workScheduleMode(WorkScheduleMode.STANDARD_FIXED).build()));
        when(employmentProfileRepository.findByUserId(11L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(11L).startDate(LocalDate.of(2026, 1, 1)).workScheduleMode(WorkScheduleMode.ROTATING_ROSTER).build()));
        when(employmentProfileRepository.findByUserId(12L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(12L).startDate(LocalDate.of(2026, 1, 1)).workScheduleMode(WorkScheduleMode.STANDARD_FIXED).build()));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(eq(10L), any(Date.class), any(Date.class)))
                .thenReturn(List.of());

        WorkingDayService workingDayService = new WorkingDayService("1,2,3,4,5");
        EffectiveDayRuleService effectiveDayRuleService = new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);
        DefaultShiftScheduleService defaultShiftService = new DefaultShiftScheduleService(
                userRepo, shiftRepo, userShiftScheduleRepository, workingDayService, employmentProfileRepository);
        ReflectionTestUtils.setField(defaultShiftService, "effectiveDayRuleService", effectiveDayRuleService);

        int created = defaultShiftService.assignDefaultShiftForActiveUsersOnDate(sat, null);
        assertThat(created).isEqualTo(1);

        ArgumentCaptor<UserShiftSchedule> captor = ArgumentCaptor.forClass(UserShiftSchedule.class);
        verify(userShiftScheduleRepository).save(captor.capture());
        assertThat(captor.getValue().getUser().getId()).isEqualTo(10L);
    }
}
