package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.WorkScheduleMode;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetDailyLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetDailyLineRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.attendance.service.AttendanceService;
import com.attendance.module.attendance.service.DailyTimesheetSnapshotService;
import com.attendance.module.attendance.service.TimesheetDraftService;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.ResolvedShift;
import com.attendance.module.leave.service.workday.ResolvedWorkday;
import com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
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
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Bộ kiểm thử hồi quy toàn diện cho lõi giải lịch thống nhất LIFO (Last-Write-Wins) giữa:
 * {@code calendar_exceptions} ↔ {@code user_shift_schedules} ↔ {@code employee_requests (OVERTIME)}
 * xuyên suốt {@link EffectiveDayRuleService}, {@link WorkdayResolutionCoordinator},
 * {@link TimesheetDraftService} và {@link DailyTimesheetSnapshotService}.
 */
@ExtendWith(MockitoExtension.class)
class UnifiedLifoWorkdayAndScheduleTest {

    @Mock private CalendarExceptionRepository calendarExceptionRepository;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private LeaveRequestDayRepository leaveRequestDayRepository;
    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private UserRepository userRepository;
    @Mock private ContractSalaryVersionRepository salaryVersionRepository;
    @Mock private AttendanceService attendanceService;
    @Mock private OvertimeSnapshotService overtimeSnapshotService;
    @Mock private TimesheetDailyLineRepository dailyRepository;
    @Mock private TimesheetLineRepository lineRepository;
    @Mock private JdbcTemplate jdbc;

    private WorkingDayService workingDayService;
    private EffectiveDayRuleService effectiveDayRuleService;
    private WorkdayResolutionCoordinator coordinator;
    private TimesheetDraftService draftService;
    private DailyTimesheetSnapshotService snapshotService;

    private Branch hqBranch;
    private Department hrDept;
    private User userNhung;
    private User userDung;
    private Shift officeShift;
    private Shift nightOtShift;

    @BeforeEach
    void setUp() {
        workingDayService = new WorkingDayService("1,2,3,4,5", null, calendarExceptionRepository);
        effectiveDayRuleService = new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);
        coordinator = new WorkdayResolutionCoordinator(
                effectiveDayRuleService,
                scheduleRepository,
                leaveRequestDayRepository,
                employmentProfileRepository,
                WorkdayResolutionCoordinator.defaultRules()
        );
        ReflectionTestUtils.setField(coordinator, "employeeRequestRepository", employeeRequestRepository);
        ReflectionTestUtils.setField(coordinator, "shiftRepository", shiftRepository);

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
        ReflectionTestUtils.setField(draftService, "shiftRepository", shiftRepository);

        OvertimePolicyService overtimePolicyService = new OvertimePolicyService(jdbc, calendarExceptionRepository, workingDayService);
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

        hqBranch = Branch.builder().id(1L).branchName("Trụ sở chính").build();
        hrDept = Department.builder().id(3L).departmentName("Phòng Nhân sự").branch(hqBranch).build();
        userNhung = User.builder().id(19L).fullName("Đặng Hồng Nhung").branch(hqBranch).departmentEntity(hrDept).build();
        userDung = User.builder().id(1308L).fullName("Mã Kim Dũng").branch(hqBranch).departmentEntity(hrDept).build();

        officeShift = Shift.builder()
                .id(5L).shiftCode("CA_HANH_CHINH").shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0)).breakEndTime(LocalTime.of(13, 0))
                .breakDurationMinutes(60).isOvernight(false).status(AccountStatus.ACTIVE).build();
        nightOtShift = Shift.builder()
                .id(12L).shiftCode("CA_OT_DEM").shiftName("Ca OT đêm (20:00 - 06:00)")
                .startTime(LocalTime.of(20, 0)).endTime(LocalTime.of(6, 0))
                .breakDurationMinutes(0).isOvernight(true).status(AccountStatus.ACTIVE).build();

        lenient().when(employmentProfileRepository.findByUserId(anyLong()))
                .thenReturn(Optional.of(EmploymentProfile.builder()
                        .userId(19L).workScheduleMode(WorkScheduleMode.STANDARD_FIXED)
                        .employmentStatus(EmploymentStatus.ACTIVE).startDate(LocalDate.of(2026, 1, 1)).build()));
        lenient().when(leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(anyLong(), any(), any()))
                .thenReturn(List.of());
        lenient().when(employeeRequestRepository.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                any(), anyLong(), any(), any(), any())).thenReturn(List.of());
        lenient().when(calendarExceptionRepository.findActiveOverridesOnDate(any(), any())).thenReturn(List.of());
        lenient().when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());
        lenient().when(dailyRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(lineRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(salaryVersionRepository.findAll()).thenReturn(List.of());
        lenient().when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of());
        lenient().when(employeeRequestRepository.findByRequestTypeAndStatusAndStartDateBetween(any(), any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(overtimeSnapshotService.capture(any(), any(), any(), any())).thenReturn(List.of());
        lenient().when(attendanceService.calculateApprovedOvertimeMinutes(any(), any(), any(), any(), any())).thenReturn(0);
    }

    @Test
    @DisplayName("1. Ca tự động sinh (updatedAt=null) bị ngoại lệ nghỉ (COMPENSATORY_OFF) đè -> SWAP_OFF & effectiveShifts rỗng")
    void autoSeededShiftSuppressedByCompensatoryOff() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy bỏ lịch làm việc ngày thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule autoOffice = schedule(4385L, userNhung, officeShift, sat, "Tự động phân ca hành chính mặc định", null);

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(autoOffice));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, sat);
        assertThat(day.dayState()).isEqualTo(DayState.ADJUSTED_OFF);
        assertThat(day.isDayOff()).isTrue();
        assertThat(day.isWorkingDay()).isFalse();
        assertThat(day.effectiveShifts()).isEmpty();
        assertThat(day.assignedSchedules()).isEmpty();
    }

    @Test
    @DisplayName("2. Phân ca thủ công TRƯỚC ngoại lệ nghỉ (schedule.updatedAt < exception.updatedAt) -> Ngoại lệ đến sau thắng")
    void manualShiftBeforeExceptionIsOverriddenByNewerException() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        UserShiftSchedule earlyManual = schedule(4600L, userNhung, nightOtShift, sat, "Phân ca trước",
                LocalDateTime.of(2026, 12, 20, 10, 0));
        CalendarException cancelSat = compOff(11L, sat, "Hủy làm thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(earlyManual));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, sat);
        assertThat(day.dayState()).isEqualTo(DayState.ADJUSTED_OFF);
        assertThat(day.isDayOff()).isTrue();
        assertThat(day.effectiveShifts()).isEmpty();
    }

    @Test
    @DisplayName("3. Phân ca thủ công SAU ngoại lệ nghỉ (kịch bản Nhung 26/12): Ca hành chính cũ bị ẩn, CA_OT_DEM mới đè lên & hiện")
    void manualShiftAfterExceptionOverridesDayOffAndSuppressesOldAutoShift() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy bỏ lịch làm việc ngày thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule autoOffice = schedule(4385L, userNhung, officeShift, sat, "Tự động phân ca hành chính mặc định", null);
        UserShiftSchedule manualNight = schedule(4639L, userNhung, nightOtShift, sat, "Phân ca đêm bổ sung",
                LocalDateTime.of(2026, 12, 26, 22, 8));

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(autoOffice, manualNight));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, sat);
        assertThat(day.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(day.isDayOff()).isFalse();
        assertThat(day.isWorkingDay()).isTrue();
        assertThat(day.hasExceptionOverride()).isTrue();
        assertThat(day.effectiveShifts()).hasSize(1);

        ResolvedShift active = day.effectiveShifts().get(0);
        assertThat(active.shiftId()).isEqualTo(12L);
        assertThat(active.shiftCode()).isEqualTo("CA_OT_DEM");
        assertThat(active.isOvertime()).isFalse();
        assertThat(active.overridesDayOff()).isTrue();
        assertThat(active.startTime()).isEqualTo("20:00");
        assertThat(active.endTime()).isEqualTo("06:00");
        assertThat(day.overriddenRules()).anyMatch(s -> s.contains("Hủy bỏ lịch làm việc ngày thứ 7"));
    }

    @Test
    @DisplayName("4. LIFO 2 chiều: Ngoại lệ nghỉ #1 -> Phân ca thủ công -> Ngoại lệ nghỉ #2 mới hơn nữa => Ngoại lệ #2 lại thắng")
    void newerExceptionAfterManualShiftReOverridesManualShift() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException ex1 = compOff(11L, sat, "Hủy lịch lần 1", LocalDateTime.of(2026, 12, 22, 10, 0));
        UserShiftSchedule manualNight = schedule(4639L, userNhung, nightOtShift, sat, "Phân ca đêm",
                LocalDateTime.of(2026, 12, 24, 15, 0));
        CalendarException ex2 = compOff(15L, sat, "Hủy khẩn cấp lần 2 do mất điện", LocalDateTime.of(2026, 12, 26, 18, 0));

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(ex1, ex2));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(manualNight));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, sat);
        assertThat(day.dayState()).isEqualTo(DayState.ADJUSTED_OFF);
        assertThat(day.isDayOff()).isTrue();
        assertThat(day.ruleTitle()).isEqualTo("Hủy khẩn cấp lần 2 do mất điện");
        assertThat(day.effectiveShifts()).isEmpty();
    }

    @Test
    @DisplayName("5. Phân ca thủ công SAU ngày lễ (PUBLIC_HOLIDAY) -> Đè lễ cho nhân sự được phân, nhân sự khác vẫn nghỉ lễ")
    void manualShiftAfterPublicHolidayOverridesOnlyForAssignedUser() {
        LocalDate holidayDate = LocalDate.of(2026, 12, 3);
        CalendarException holiday = CalendarException.builder()
                .id(20L).title("Ngày lễ thử nghiệm").dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(holidayDate).endDate(holidayDate)
                .isWorkingDay(false).countsInNominalWorkdays(false).otDayType("HOLIDAY")
                .status(AccountStatus.ACTIVE)
                .updatedAt(Timestamp.valueOf(LocalDateTime.of(2026, 11, 20, 9, 0)))
                .build();
        UserShiftSchedule nhungManual = schedule(5001L, userNhung, nightOtShift, holidayDate, "Trực lễ",
                LocalDateTime.of(2026, 12, 1, 14, 0));
        UserShiftSchedule dungAuto = schedule(5002L, userDung, officeShift, holidayDate, "Tự động phân ca", null);

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(holiday));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(holidayDate), Date.valueOf(holidayDate)))
                .thenReturn(List.of(nhungManual));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(1308L, Date.valueOf(holidayDate), Date.valueOf(holidayDate)))
                .thenReturn(List.of(dungAuto));

        ResolvedWorkday nhungDay = coordinator.resolveDay(userNhung, holidayDate);
        assertThat(nhungDay.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(nhungDay.isDayOff()).isFalse();
        assertThat(nhungDay.effectiveShifts()).hasSize(1);
        assertThat(nhungDay.effectiveShifts().get(0).overridesDayOff()).isTrue();
        assertThat(nhungDay.rule().otDayType()).isEqualTo("HOLIDAY");

        ResolvedWorkday dungDay = coordinator.resolveDay(userDung, holidayDate);
        assertThat(dungDay.dayState()).isEqualTo(DayState.PUBLIC_HOLIDAY);
        assertThat(dungDay.isPublicHoliday()).isTrue();
        assertThat(dungDay.effectiveShifts()).isEmpty();
    }

    @Test
    @DisplayName("6. Phân ca thủ công SAU ngừng việc bão lũ (STOP_WORK_EXCUSED) -> Đè ngừng việc thành đi làm")
    void manualShiftAfterStopWorkExcusedOverridesToWorkingDay() {
        LocalDate stormDay = LocalDate.of(2026, 12, 10);
        CalendarException stopWork = CalendarException.builder()
                .id(25L).title("Nghỉ bão").dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(stormDay).endDate(stormDay)
                .isWorkingDay(false).countsInNominalWorkdays(true).excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY").status(AccountStatus.ACTIVE)
                .updatedAt(Timestamp.valueOf(LocalDateTime.of(2026, 12, 9, 18, 0)))
                .build();
        UserShiftSchedule manualDuty = schedule(5100L, userNhung, officeShift, stormDay, "Trực ứng cứu bão",
                LocalDateTime.of(2026, 12, 9, 20, 0));

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(stopWork));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(stormDay), Date.valueOf(stormDay)))
                .thenReturn(List.of(manualDuty));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, stormDay);
        assertThat(day.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(day.isWorkingDay()).isTrue();
        assertThat(day.effectiveShifts()).hasSize(1);
        assertThat(day.effectiveShifts().get(0).overridesDayOff()).isTrue();
    }

    @Test
    @DisplayName("7. Phân ca thủ công vào Chủ Nhật thường (WEEKLY_REST, không có ngoại lệ) -> Hiện ca; ca auto (updatedAt=null) thì không")
    void manualShiftOnNormalWeekendOverridesWeeklyRestWhileAutoDoesNot() {
        LocalDate sun = LocalDate.of(2026, 12, 27); // Chủ nhật
        UserShiftSchedule manualSun = schedule(5200L, userNhung, nightOtShift, sun, "Trực Chủ Nhật",
                LocalDateTime.of(2026, 12, 26, 12, 0));
        UserShiftSchedule autoSun = schedule(5201L, userDung, officeShift, sun, "Tự động", null);

        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(sun), Date.valueOf(sun)))
                .thenReturn(List.of(manualSun));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(1308L, Date.valueOf(sun), Date.valueOf(sun)))
                .thenReturn(List.of(autoSun));

        ResolvedWorkday nhungDay = coordinator.resolveDay(userNhung, sun);
        assertThat(nhungDay.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(nhungDay.isWorkingDay()).isTrue();
        assertThat(nhungDay.effectiveShifts()).hasSize(1);
        assertThat(nhungDay.effectiveShifts().get(0).overridesDayOff()).isTrue();

        ResolvedWorkday dungDay = coordinator.resolveDay(userDung, sun);
        assertThat(dungDay.dayState()).isEqualTo(DayState.WEEKLY_REST);
        assertThat(dungDay.isDayOff()).isTrue();
        assertThat(dungDay.effectiveShifts()).isEmpty();
    }

    @Test
    @DisplayName("8. Trùng chính xác mốc thời gian (schedule.updatedAt == exception.updatedAt) -> Ngoại lệ giữ ưu thế")
    void exactEqualTimestampKeepsExceptionPrecedence() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        LocalDateTime exact = LocalDateTime.of(2026, 12, 25, 10, 0, 0);
        CalendarException cancelSat = compOff(11L, sat, "Hủy lịch", exact);
        UserShiftSchedule sameTimeShift = schedule(5300L, userNhung, nightOtShift, sat, "Cùng mốc", exact);

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(sameTimeShift));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, sat);
        assertThat(day.dayState()).isEqualTo(DayState.ADJUSTED_OFF);
        assertThat(day.effectiveShifts()).isEmpty();
    }

    @Test
    @DisplayName("9. Đơn OVERTIME đã duyệt trên ngày SWAP_OFF (kịch bản Mã Kim Dũng 26/12) -> Gộp thẳng vào effectiveShifts của lõi")
    void approvedOvertimeOnSwapOffAppearsInUnifiedEffectiveShifts() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy bỏ lịch làm việc ngày thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        EmployeeRequest otReq = EmployeeRequest.builder()
                .id(117L).user(userDung).requestType(EmployeeRequestType.OVERTIME).status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(sat)).endDate(Date.valueOf(sat))
                .payloadJson("{\"otShiftId\":12,\"otStartAt\":\"2026-12-26 20:00:00\",\"otEndAt\":\"2026-12-27 06:00:00\"}")
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(1308L, Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(schedule(4386L, userDung, officeShift, sat, "Tự động", null)));
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                EmployeeRequestType.OVERTIME, 1308L, List.of(ApprovalStatus.APPROVED), Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(otReq));
        when(shiftRepository.findAllById(Set.of(12L))).thenReturn(List.of(nightOtShift));

        ResolvedWorkday day = coordinator.resolveDay(userDung, sat);
        assertThat(day.dayState()).isEqualTo(DayState.ADJUSTED_OFF);
        assertThat(day.hasApprovedOvertime()).isTrue();
        assertThat(day.effectiveShifts()).hasSize(1);
        ResolvedShift ot = day.effectiveShifts().get(0);
        assertThat(ot.isOvertime()).isTrue();
        assertThat(ot.otRequestId()).isEqualTo(117L);
        assertThat(ot.shiftId()).isEqualTo(12L);
        assertThat(ot.startTime()).isEqualTo("20:00");
        assertThat(ot.endTime()).isEqualTo("06:00");
    }

    @Test
    @DisplayName("10. Hồi quy bug includedShiftIds: Ca trùng shiftId với đơn OVERTIME đã duyệt -> KHÔNG nuốt đơn OT")
    void approvedOvertimeWithSameShiftIdAsRegularScheduleIsNotSwallowed() {
        LocalDate mon = LocalDate.of(2026, 12, 28); // Thứ 2 đi làm bình thường
        UserShiftSchedule regular = schedule(6001L, userNhung, nightOtShift, mon, "Ca chính",
                LocalDateTime.of(2026, 12, 26, 10, 0));
        EmployeeRequest otReq = EmployeeRequest.builder()
                .id(200L).user(userNhung).requestType(EmployeeRequestType.OVERTIME).status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(mon)).endDate(Date.valueOf(mon))
                .payloadJson("{\"otShiftId\":12,\"otStartAt\":\"2026-12-28 20:00:00\",\"otEndAt\":\"2026-12-29 06:00:00\"}")
                .build();

        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(mon), Date.valueOf(mon)))
                .thenReturn(List.of(regular));
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                EmployeeRequestType.OVERTIME, 19L, List.of(ApprovalStatus.APPROVED), Date.valueOf(mon), Date.valueOf(mon)))
                .thenReturn(List.of(otReq));
        when(shiftRepository.findAllById(Set.of(12L))).thenReturn(List.of(nightOtShift));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, mon);
        assertThat(day.effectiveShifts()).hasSize(2);
        assertThat(day.effectiveShifts().stream().filter(s -> !s.isOvertime()).count()).isEqualTo(1);
        assertThat(day.effectiveShifts().stream().filter(ResolvedShift::isOvertime).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("11. Phân ca thủ công đè ngày nghỉ + Đơn OT đã duyệt cùng ngày -> Hiện đủ cả ca phân bổ sung lẫn ca OT")
    void manualOverrideShiftAndApprovedOvertimeCoexistCleanly() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule manualOffice = schedule(6100L, userNhung, officeShift, sat, "Trực hành chính",
                LocalDateTime.of(2026, 12, 26, 9, 0));
        EmployeeRequest otReq = EmployeeRequest.builder()
                .id(201L).user(userNhung).requestType(EmployeeRequestType.OVERTIME).status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(sat)).endDate(Date.valueOf(sat))
                .payloadJson("{\"otShiftId\":12,\"otStartAt\":\"2026-12-26 20:00:00\",\"otEndAt\":\"2026-12-27 06:00:00\"}")
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(19L, Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(manualOffice));
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                EmployeeRequestType.OVERTIME, 19L, List.of(ApprovalStatus.APPROVED), Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(otReq));
        when(shiftRepository.findAllById(Set.of(12L))).thenReturn(List.of(nightOtShift));

        ResolvedWorkday day = coordinator.resolveDay(userNhung, sat);
        assertThat(day.dayState()).isEqualTo(DayState.WORKDAY_ASSIGNED);
        assertThat(day.hasApprovedOvertime()).isTrue();
        assertThat(day.effectiveShifts()).hasSize(2);
        assertThat(day.effectiveShifts().get(0).shiftId()).isEqualTo(5L);
        assertThat(day.effectiveShifts().get(0).overridesDayOff()).isTrue();
        assertThat(day.effectiveShifts().get(1).shiftId()).isEqualTo(12L);
        assertThat(day.effectiveShifts().get(1).isOvertime()).isTrue();
    }

    @Test
    @DisplayName("12. PeriodRuleResolver (preload batch) khớp 100% kết quả với EffectiveDayRuleService.resolveForSchedule trực tiếp")
    void preloadedPeriodRuleResolverMatchesDirectResolveForSchedule() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule oldAuto = schedule(4385L, userNhung, officeShift, sat, "Auto", null);
        UserShiftSchedule newerManual = schedule(4639L, userNhung, nightOtShift, sat, "Manual",
                LocalDateTime.of(2026, 12, 26, 22, 8));

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));

        EffectiveDayRuleService.PeriodRuleResolver preloaded = effectiveDayRuleService.preloadResolver();
        assertThat(preloaded.resolveForSchedule(userNhung, sat, oldAuto))
                .isEqualTo(effectiveDayRuleService.resolveForSchedule(userNhung, sat, oldAuto));
        assertThat(preloaded.resolveForSchedule(userNhung, sat, newerManual))
                .isEqualTo(effectiveDayRuleService.resolveForSchedule(userNhung, sat, newerManual));
        assertThat(preloaded.isScheduleOverridingDayOff(userNhung, sat, oldAuto)).isFalse();
        assertThat(preloaded.isScheduleOverridingDayOff(userNhung, sat, newerManual)).isTrue();
    }

    @Test
    @DisplayName("13. TimesheetDraftService đồng bộ LIFO: ẩn ca tự động cũ bị hủy, tính công cho ca phân thủ công sau ngoại lệ")
    void timesheetDraftHonorsLifoManualShiftAfterCompensatoryOff() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule oldAuto = schedule(4385L, userNhung, officeShift, sat, "Tự động", null);
        UserShiftSchedule manualNight = schedule(4639L, userNhung, nightOtShift, sat, "Phân ca đêm",
                LocalDateTime.of(2026, 12, 26, 22, 8));
        TimesheetPeriod period = TimesheetPeriod.builder()
                .id(3L).month(12).year(2026).currentRevision(1)
                .startDate(sat).endDate(sat).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByScheduleDateBetween(Date.valueOf(sat), Date.valueOf(sat)))
                .thenReturn(List.of(oldAuto, manualNight));
        when(userRepository.findAll()).thenReturn(List.of(userNhung));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(
                EmploymentProfile.builder().userId(19L).employmentStatus(EmploymentStatus.ACTIVE)
                        .startDate(LocalDate.of(2026, 1, 1)).build()));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(Date.valueOf(sat), Date.valueOf(sat), Set.of(19L)))
                .thenReturn(List.of(Attendance.builder()
                        .id(9001L).user(userNhung).shift(nightOtShift).date(Date.valueOf(sat))
                        .status(AttendanceStatus.ON_TIME)
                        .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 26, 20, 0)))
                        .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 27, 6, 0)))
                        .workedMinutes(600).overtimeMinutes(0).build()));

        TimesheetDepartmentDraftDTO draft = draftService.preview(period, 3L, sat);
        assertThat(draft.scheduledShifts()).isEqualTo(1); // Chỉ tính CA_OT_DEM (không tính Ca hành chính cũ)
        assertThat(draft.recordedShifts()).isEqualTo(1);
        assertThat(draft.unresolvedShifts()).isEqualTo(0);
        assertThat(draft.recordedHours()).isEqualByComparingTo(new BigDecimal("10.00"));
    }

    @Test
    @DisplayName("14. DailyTimesheetSnapshotService đồng bộ LIFO: khóa công thành công cho chấm công trên ca phân sau ngoại lệ")
    void timesheetSnapshotAllowsWorkedAttendanceOnLifoManualShiftAfterException() {
        LocalDate fri = LocalDate.of(2026, 12, 25);
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule friOffice = schedule(4384L, userNhung, officeShift, fri, "Tự động", null);
        UserShiftSchedule satAuto = schedule(4385L, userNhung, officeShift, sat, "Tự động", null);
        UserShiftSchedule satManual = schedule(4639L, userNhung, nightOtShift, sat, "Phân ca đêm",
                LocalDateTime.of(2026, 12, 26, 22, 8));

        Attendance friAtt = Attendance.builder()
                .id(9100L).user(userNhung).shift(officeShift).date(Date.valueOf(fri))
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 8, 0)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 17, 0)))
                .workedMinutes(480).overtimeMinutes(0).build();
        Attendance satAtt = Attendance.builder()
                .id(9101L).user(userNhung).shift(nightOtShift).date(Date.valueOf(sat))
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 26, 20, 0)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 27, 6, 0)))
                .workedMinutes(600).overtimeMinutes(0).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(userRepository.findAll()).thenReturn(List.of(userNhung));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(
                EmploymentProfile.builder().id(1L).userId(19L).employmentStatus(EmploymentStatus.ACTIVE)
                        .startDate(LocalDate.of(2026, 1, 1)).build()));
        when(scheduleRepository.findByScheduleDateBetween(Date.valueOf(fri), Date.valueOf(sat)))
                .thenReturn(List.of(friOffice, satAuto, satManual));
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(Date.valueOf(fri.minusDays(1)), Date.valueOf(sat)))
                .thenReturn(List.of(friAtt, satAtt));
        when(attendanceService.calculateActualWorkingMinutesPreloaded(any(), any(), any(), any(), any(), any(boolean.class), any()))
                .thenReturn(java.util.OptionalInt.empty());
        when(attendanceService.calculateApprovedOvertimeMinutesPreloaded(any(), any(), any(), any()))
                .thenReturn(java.util.OptionalInt.empty());
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eqShift(officeShift), any(), any())).thenReturn(480);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eqShift(nightOtShift), any(), any())).thenReturn(600);

        snapshotService.snapshot(3L, 5, fri, sat);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());
        TimesheetDailyLine satRow = dailyCaptor.getValue().stream()
                .filter(d -> sat.equals(d.getWorkDate())).findFirst().orElseThrow();
        assertThat(satRow.getSourceStatus()).isEqualTo("WORKED");
        assertThat(satRow.getPaidHours()).isEqualByComparingTo(new BigDecimal("10.00"));
    }

    @Test
    @DisplayName("15. Chấm công ngày nghỉ khi KHÔNG có phân ca sau ngoại lệ và KHÔNG có đơn OT -> Vẫn bị chặn khi khóa công")
    void timesheetSnapshotStillBlocksAttendanceWithoutManualOverrideOrApprovedOt() {
        LocalDate fri = LocalDate.of(2026, 12, 25);
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule friOffice = schedule(4384L, userNhung, officeShift, fri, "Tự động", null);
        UserShiftSchedule satAuto = schedule(4385L, userNhung, officeShift, sat, "Tự động", null);

        Attendance friAtt = Attendance.builder()
                .id(9100L).user(userNhung).shift(officeShift).date(Date.valueOf(fri))
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 8, 0)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 17, 0)))
                .workedMinutes(480).overtimeMinutes(0).build();
        Attendance unauthorizedSatAtt = Attendance.builder()
                .id(9102L).user(userNhung).shift(officeShift).date(Date.valueOf(sat))
                .status(AttendanceStatus.ON_TIME)
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 26, 8, 0)))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 26, 17, 0)))
                .workedMinutes(480).overtimeMinutes(0).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(userRepository.findAll()).thenReturn(List.of(userNhung));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(
                EmploymentProfile.builder().id(1L).userId(19L).employmentStatus(EmploymentStatus.ACTIVE)
                        .startDate(LocalDate.of(2026, 1, 1)).build()));
        when(scheduleRepository.findByScheduleDateBetween(Date.valueOf(fri), Date.valueOf(sat)))
                .thenReturn(List.of(friOffice, satAuto));
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(Date.valueOf(fri.minusDays(1)), Date.valueOf(sat)))
                .thenReturn(List.of(friAtt, unauthorizedSatAtt));
        when(attendanceService.calculateActualWorkingMinutesPreloaded(any(), any(), any(), any(), any(), any(boolean.class), any()))
                .thenReturn(java.util.OptionalInt.empty());
        when(attendanceService.calculateApprovedOvertimeMinutesPreloaded(any(), any(), any(), any()))
                .thenReturn(java.util.OptionalInt.empty());
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), eqShift(officeShift), any(), any())).thenReturn(480);

        AppException ex = assertThrows(AppException.class, () -> snapshotService.snapshot(3L, 6, fri, sat));
        assertThat(ex.getMessage()).contains("cần đơn tăng ca được duyệt");
    }

    @Test
    @DisplayName("16. filterEffectiveSchedules (1 đầu mối LIFO): loại ca tự động bị ngoại lệ nghỉ đè, giữ ca thủ công bổ sung")
    void filterEffectiveSchedulesDropsSuppressedAndKeepsManualOverride() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule oldAuto = schedule(4385L, userNhung, officeShift, sat, "Tự động", null);
        UserShiftSchedule manualOt = schedule(4639L, userNhung, nightOtShift, sat, "Bổ sung",
                LocalDateTime.of(2026, 12, 26, 22, 8));

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));

        List<UserShiftSchedule> filtered = coordinator.filterEffectiveSchedules(List.of(oldAuto, manualOt));
        assertThat(filtered).hasSize(1);
        assertThat(filtered.get(0).getId()).isEqualTo(4639L);
    }

    @Test
    @DisplayName("17. assertCanAssignShift (1 đầu mối): chặn phân trùng chính ca đang hiệu lực trong cùng ngày")
    void assertCanAssignShiftRejectsDuplicateActiveSameShift() {
        LocalDate sun = LocalDate.of(2026, 12, 27);
        UserShiftSchedule existingManual = schedule(4638L, userDung, officeShift, sun, "",
                LocalDateTime.of(2026, 12, 26, 23, 53, 21));

        when(scheduleRepository.findByUserIdAndScheduleDateBetween(1308L, Date.valueOf(sun.minusDays(1)), Date.valueOf(sun.plusDays(1))))
                .thenReturn(List.of(existingManual));

        AppException ex = assertThrows(AppException.class,
                () -> coordinator.assertCanAssignShift(userDung, officeShift, sun, null));
        assertThat(ex.getMessage()).contains("Nhân viên đã được phân ca Ca hành chính trong ngày 27/12/2026");
    }

    @Test
    @DisplayName("18. assertCanScheduleOvertime (1 đầu mối): bỏ qua ca cũ bị ngoại lệ nghỉ đè theo LIFO, chặn ca hiệu lực và đơn OT trùng giờ")
    void assertCanScheduleOvertimeRespectsLifoAndBlocksActiveOverlap() {
        LocalDate sat = LocalDate.of(2026, 12, 26);
        CalendarException cancelSat = compOff(11L, sat, "Hủy thứ 7", LocalDateTime.of(2026, 12, 22, 23, 0));
        UserShiftSchedule oldAutoOffice = schedule(4390L, userDung, officeShift, sat, "Tự động", null);

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(cancelSat));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(1308L), any(Date.class), any(Date.class)))
                .thenReturn(List.of(oldAutoOffice));
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                eq(EmployeeRequestType.OVERTIME), eq(1308L), anyList(), any(Date.class), any(Date.class)))
                .thenReturn(List.of());

        // Ca cũ bị hủy bởi COMPENSATORY_OFF -> đăng ký OT ban ngày trên ngày nghỉ KHÔNG bị chặn oan
        coordinator.assertCanScheduleOvertime(
                userDung, officeShift, sat,
                LocalDateTime.of(2026, 12, 26, 8, 0),
                LocalDateTime.of(2026, 12, 26, 12, 0),
                null
        );

        // Nếu có đơn OT PENDING trùng giờ (khác excludedRequestId) -> CHẶN NGAY
        EmployeeRequest existingPending = EmployeeRequest.builder()
                .id(500L).user(userDung).requestType(EmployeeRequestType.OVERTIME).status(ApprovalStatus.PENDING)
                .startDate(Date.valueOf(sat)).endDate(Date.valueOf(sat))
                .payloadJson("{\"otShiftId\":12,\"otStartAt\":\"2026-12-26 20:00:00\",\"otEndAt\":\"2026-12-27 06:00:00\"}")
                .build();
        when(employeeRequestRepository.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                eq(EmployeeRequestType.OVERTIME), eq(1308L), anyList(), any(Date.class), any(Date.class)))
                .thenReturn(List.of(existingPending));

        assertThrows(AppException.class, () -> coordinator.assertCanScheduleOvertime(
                userDung, nightOtShift, sat,
                LocalDateTime.of(2026, 12, 26, 21, 0),
                LocalDateTime.of(2026, 12, 27, 2, 0),
                null
        ));

        // Khi tái thẩm định lúc duyệt chính đơn #500 (excludedRequestId = 500L) -> KHÔNG tự đụng chính mình
        coordinator.assertCanScheduleOvertime(
                userDung, nightOtShift, sat,
                LocalDateTime.of(2026, 12, 26, 20, 0),
                LocalDateTime.of(2026, 12, 27, 6, 0),
                500L
        );
    }

    private Shift eqShift(Shift target) {
        return org.mockito.ArgumentMatchers.argThat(s -> s != null && target.getId().equals(s.getId()));
    }

    private CalendarException compOff(Long id, LocalDate date, String title, LocalDateTime updatedAt) {
        return CalendarException.builder()
                .id(id).title(title).dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(date).endDate(date)
                .isWorkingDay(false).countsInNominalWorkdays(false)
                .otDayType("REST_DAY").status(AccountStatus.ACTIVE)
                .createdAt(Timestamp.valueOf(updatedAt))
                .updatedAt(Timestamp.valueOf(updatedAt))
                .build();
    }

    private UserShiftSchedule schedule(Long id, User user, Shift shift, LocalDate date, String note, LocalDateTime updatedAt) {
        return UserShiftSchedule.builder()
                .id(id).user(user).shift(shift).department(user.getDepartmentEntity())
                .scheduleDate(Date.valueOf(date)).note(note).updatedAt(updatedAt)
                .build();
    }
}
