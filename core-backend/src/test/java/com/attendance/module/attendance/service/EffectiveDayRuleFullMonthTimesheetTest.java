package com.attendance.module.attendance.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.EmploymentStatus;
import com.attendance.exception.AppException;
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
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.LeaveRequestDay;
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
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Bộ kiểm thử tổng hợp đa kịch bản cho luồng tính công – lương theo {@link EffectiveDayRuleService}:
 * <ol>
 *   <li>Bảng công trọn tháng 07/2025 cho 1 nhân viên với 18 tình huống hỗn hợp + OT đa bậc (WORKDAY 150%,
 *       làm bù T7 150%, lễ chi nhánh 300%, OT qua ranh giới DAY/NIGHT) + đồng bộ bản nháp + công thức lương.</li>
 *   <li>Bảng công trọn tháng cho nhân viên CA ĐÊM (22:00–06:00) gặp ngoại lệ ca ngày, waiveLate, ngừng việc, lễ.</li>
 *   <li>Đa nhân viên trong cùng kỳ công (độ đặc hiệu 4 tầng + nhân viên vào làm/nghỉ việc giữa tháng).</li>
 *   <li>Negative / Guardrails: chặn chấm công ngày lễ không có đơn OT, xung đột nghỉ phép, thiếu chấm công.</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
class EffectiveDayRuleFullMonthTimesheetTest {

    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private ContractSalaryVersionRepository salaryVersionRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private CalendarExceptionRepository calendarExceptionRepository;
    @Mock private AttendanceService attendanceService;
    @Mock private TimesheetDailyLineRepository dailyRepository;
    @Mock private TimesheetLineRepository lineRepository;
    @Mock private JdbcTemplate jdbc;

    private WorkingDayService workingDayService;
    private EffectiveDayRuleService effectiveDayRuleService;
    private OvertimePolicyService overtimePolicyService;
    private OvertimeSnapshotService overtimeSnapshotService;
    private DailyTimesheetSnapshotService snapshotService;
    private TimesheetDraftService draftService;

    private Shift officeShift;
    private Shift nightShift;
    private Branch hanoiBranch;
    private Branch danangBranch;
    private Department engDept;
    private Department opsDept;
    private User employee;

    @BeforeEach
    void setUp() {
        workingDayService = new WorkingDayService("1,2,3,4,5");
        effectiveDayRuleService = new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);
        overtimePolicyService = new OvertimePolicyService(jdbc, calendarExceptionRepository, workingDayService);
        ReflectionTestUtils.setField(overtimePolicyService, "effectiveDayRuleService", effectiveDayRuleService);
        overtimeSnapshotService = new OvertimeSnapshotService(overtimePolicyService, jdbc);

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
                .shiftCode("HC")
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 0))
                .breakDurationMinutes(60)
                .isOvernight(false)
                .status(AccountStatus.ACTIVE)
                .build();

        nightShift = Shift.builder()
                .id(2L)
                .shiftCode("DEM")
                .shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0))
                .breakDurationMinutes(0)
                .isOvernight(true)
                .status(AccountStatus.ACTIVE)
                .build();

        hanoiBranch = Branch.builder().id(1L).branchName("Chi nhánh Hà Nội").build();
        danangBranch = Branch.builder().id(2L).branchName("Chi nhánh Đà Nẵng").build();
        engDept = Department.builder().id(10L).departmentName("Kỹ thuật").build();
        opsDept = Department.builder().id(20L).departmentName("Vận hành").build();

        employee = User.builder()
                .id(1001L)
                .fullName("Nguyễn Văn Tổng Hợp")
                .branch(danangBranch)
                .departmentEntity(engDept)
                .build();

        lenient().when(dailyRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(lineRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(salaryVersionRepository.findAll()).thenReturn(List.of());
        lenient().when(employeeRequestRepository.findByRequestTypeAndStatusAndStartDateBetween(any(), any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(any())).thenReturn(List.of());

        // Mock bảng overtime_rate_policies trả đúng hệ số theo (dayType, timeBand)
        lenient().when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any(), any())).thenAnswer(inv -> {
            String dayType = inv.getArgument(2);
            String timeBand = inv.getArgument(3);
            boolean night = "NIGHT".equals(timeBand);
            BigDecimal mult = switch (dayType) {
                case "HOLIDAY" -> night ? new BigDecimal("3.90") : new BigDecimal("3.00");
                case "REST_DAY" -> night ? new BigDecimal("2.70") : new BigDecimal("2.00");
                default -> night ? new BigDecimal("2.00") : new BigDecimal("1.50");
            };
            long policyId = switch (dayType) {
                case "HOLIDAY" -> night ? 32L : 31L;
                case "REST_DAY" -> night ? 22L : 21L;
                default -> night ? 12L : 11L;
            };
            return List.of(new OvertimePolicyService.Rate(policyId, dayType, timeBand, mult));
        });
    }

    @Test
    @DisplayName("1. Bảng công trọn tháng 07/2025 (18 tình huống + OT đa bậc lễ chi nhánh 300%, làm bù T7 150%, OT qua ranh giới đêm) -> chốt công, bản nháp & lương")
    void fullMonthMixedScenario_withMultiTierOtAndAllLeaveTypes() {
        YearMonth ym = YearMonth.of(2025, 7); // 31 ngày, 23 ngày T2-T6 mặc định

        LocalDate d01Normal         = LocalDate.of(2025, 7, 1);  // T3: làm đủ 08:00-17:00
        LocalDate d02LateAndEarly   = LocalDate.of(2025, 7, 2);  // T4: đi muộn 30p, về sớm 15p (08:30-16:45)
        LocalDate d03EarlyOutOnTime = LocalDate.of(2025, 7, 3);  // T5: về sớm 15:00 nguyên lương, làm 08:00-15:00
        LocalDate d04EarlyOutLate   = LocalDate.of(2025, 7, 4);  // T6: về sớm 15:00 nguyên lương, đi muộn 30p (08:30-15:00)
        LocalDate d07EarlyOutClamp  = LocalDate.of(2025, 7, 7);  // T2: về sớm 15:00 nguyên lương, ở lại 16:30 không OT -> kẹp 360p
        LocalDate d08EarlyOutAbsent = LocalDate.of(2025, 7, 8);  // T3: về sớm 15:00 nguyên lương, nhưng ABSENT -> paid=0
        LocalDate d09StormLateStart = LocalDate.of(2025, 7, 9);  // T4: vào muộn 09:00 mưa bão + waiveLate=true, check-in 09:20
        LocalDate d10HalfDayMorning = LocalDate.of(2025, 7, 10); // T5: làm nửa ca sáng 08:00-12:00 (không cắt nghỉ trưa)
        LocalDate d11StopWork70     = LocalDate.of(2025, 7, 11); // T6: nghỉ ngừng việc bão Đà Nẵng hưởng 70% (không chấm công)
        LocalDate d12MakeupSatOt    = LocalDate.of(2025, 7, 12); // T7: làm bù T7 + OT 17:30-19:30 (phải ra WORKDAY 150%, KHÔNG REST_DAY!)
        LocalDate d14DanangHolOt    = LocalDate.of(2025, 7, 14); // T2: lễ riêng Đà Nẵng + OT 08:00-12:00 (phải ra HOLIDAY 300% + hiện 4h trên Draft!)
        LocalDate d15CompOff        = LocalDate.of(2025, 7, 15); // T3: nghỉ hoán đổi (-1 nominalWorkdays)
        LocalDate d16PaidAnnual     = LocalDate.of(2025, 7, 16); // T4: nghỉ phép năm có lương (PAID_ANNUAL)
        LocalDate d17UnpaidLeave    = LocalDate.of(2025, 7, 17); // T5: nghỉ không lương (UNPAID)
        LocalDate d18NightBoundaryOt = LocalDate.of(2025, 7, 18);// T6: ngày thường + OT 21:00-23:00 (tách DAY 60p + NIGHT 60p)
        LocalDate d21EarlyOutHalfPay = LocalDate.of(2025, 7, 21);// T2: về sớm 15:00 hưởng 50% phần miễn trừ (360 + 60 = 420p = 7.00h)
        LocalDate d22PaidPersonal   = LocalDate.of(2025, 7, 22); // T3: nghỉ việc riêng hưởng lương (PAID_PERSONAL)
        LocalDate d23SocialIns75    = LocalDate.of(2025, 7, 23); // T4: nghỉ BHXH hưởng 75% (paid=6.00h, unpaid=2.00h)

        List<CalendarException> exceptions = List.of(
                CalendarException.builder()
                        .id(101L).title("Về sớm 15:00 nguyên lương (đợt 1)")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(d03EarlyOutOnTime).endDate(d04EarlyOutLate)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideEndTime(LocalTime.of(15, 0))
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(108L).title("Về sớm 15:00 nguyên lương (đợt 2)")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(d07EarlyOutClamp).endDate(d08EarlyOutAbsent)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideEndTime(LocalTime.of(15, 0))
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(102L).title("Vào muộn 09:00 mưa bão miễn phạt trễ")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(d09StormLateStart).endDate(d09StormLateStart)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideStartTime(LocalTime.of(9, 0))
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .waiveLate(true).allowRemoteWithoutGps(true)
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(103L).title("Làm nửa ca sáng 08:00-12:00")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(d10HalfDayMorning).endDate(d10HalfDayMorning)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideStartTime(LocalTime.of(8, 0)).overrideEndTime(LocalTime.of(12, 0))
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(104L).title("Ngừng việc bão Đà Nẵng hưởng 70%")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                        .branchId(danangBranch.getId())
                        .startDate(d11StopWork70).endDate(d11StopWork70)
                        .isWorkingDay(false).countsInNominalWorkdays(true)
                        .excusePayRate(new BigDecimal("0.70")).otDayType("REST_DAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(105L).title("Làm bù Thứ 7")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(d12MakeupSatOt).endDate(d12MakeupSatOt)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(106L).title("Nghỉ lễ riêng Đà Nẵng")
                        .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                        .branchId(danangBranch.getId())
                        .startDate(d14DanangHolOt).endDate(d14DanangHolOt)
                        .isWorkingDay(false).countsInNominalWorkdays(false)
                        .excusePayRate(new BigDecimal("1.00")).exemptAnnualLeave(true)
                        .otDayType("HOLIDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(107L).title("Nghỉ hoán đổi")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                        .startDate(d15CompOff).endDate(d15CompOff)
                        .isWorkingDay(false).countsInNominalWorkdays(false)
                        .excusePayRate(new BigDecimal("1.00")).exemptAnnualLeave(true)
                        .otDayType("REST_DAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(109L).title("Về sớm 15:00 hưởng 50% phần miễn trừ")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(d21EarlyOutHalfPay).endDate(d21EarlyOutHalfPay)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideEndTime(LocalTime.of(15, 0))
                        .excusePayRate(new BigDecimal("0.50")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build()
        );

        EmployeeRequest paidAnnualReq = leaveRequest(9001L, employee, d16PaidAnnual, "PAID_ANNUAL", "{}");
        EmployeeRequest unpaidLeaveReq = leaveRequest(9002L, employee, d17UnpaidLeave, "UNPAID", "{}");
        EmployeeRequest paidPersonalReq = leaveRequest(9003L, employee, d22PaidPersonal, "PAID_PERSONAL", "{}");
        EmployeeRequest socialInsReq = leaveRequest(9004L, employee, d23SocialIns75, "SOCIAL_INSURANCE",
                "{\"isPaid\":true,\"salaryRate\":75}");

        // 3 đơn OT đa bậc: làm bù T7 (12/07), lễ riêng Đà Nẵng (14/07), vắt qua ranh giới đêm 21:00-23:00 (18/07)
        EmployeeRequest otMakeupSat = otRequest(9101L, employee, d12MakeupSatOt, 1L, "2025-07-12T17:30:00", "2025-07-12T19:30:00");
        EmployeeRequest otDanangHoliday = otRequest(9102L, employee, d14DanangHolOt, 1L, "2025-07-14T08:00:00", "2025-07-14T12:00:00");
        EmployeeRequest otNightBoundary = otRequest(9103L, employee, d18NightBoundaryOt, 1L, "2025-07-18T21:00:00", "2025-07-18T23:00:00");

        List<EmployeeRequest> requests = List.of(
                paidAnnualReq, unpaidLeaveReq, paidPersonalReq, socialInsReq,
                otMakeupSat, otDanangHoliday, otNightBoundary
        );

        Map<LocalDate, Integer> approvedOtByDate = Map.of(
                d12MakeupSatOt, 120,
                d14DanangHolOt, 240,
                d18NightBoundaryOt, 120
        );

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long schedId = 1;
        long attId = 1;

        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            boolean isWeekday = d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY;
            if (!isWeekday && !d.equals(d12MakeupSatOt)) continue;

            schedules.add(UserShiftSchedule.builder()
                    .id(schedId++).user(employee).department(engDept).shift(officeShift)
                    .scheduleDate(Date.valueOf(d)).build());

            if (d.equals(d01Normal)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));
            } else if (d.equals(d02LateAndEarly)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 30), LocalTime.of(16, 45), 435, 0));
            } else if (d.equals(d03EarlyOutOnTime)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(15, 0), 360, 0));
            } else if (d.equals(d04EarlyOutLate)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 30), LocalTime.of(15, 0), 330, 0));
            } else if (d.equals(d07EarlyOutClamp)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(16, 30), 360, 0));
            } else if (d.equals(d08EarlyOutAbsent)) {
                attendances.add(Attendance.builder().id(attId++).user(employee).shift(officeShift)
                        .date(Date.valueOf(d)).status(AttendanceStatus.ABSENT).build());
            } else if (d.equals(d09StormLateStart)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(9, 20), LocalTime.of(17, 0), 400, 0));
            } else if (d.equals(d10HalfDayMorning)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(12, 0), 240, 0));
            } else if (d.equals(d11StopWork70) || d.equals(d15CompOff)) {
                // Không chấm công
            } else if (d.equals(d12MakeupSatOt)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(19, 30), 600, 120));
            } else if (d.equals(d14DanangHolOt)) {
                // Đi làm OT 4h vào ngày lễ riêng Đà Nẵng (chấm công trên đúng ca đã xếp lịch sẵn!)
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(12, 0), 240, 240));
            } else if (d.equals(d16PaidAnnual) || d.equals(d17UnpaidLeave) || d.equals(d22PaidPersonal) || d.equals(d23SocialIns75)) {
                attendances.add(Attendance.builder().id(attId++).user(employee).shift(officeShift)
                        .date(Date.valueOf(d)).status(AttendanceStatus.APPROVED_LEAVE).build());
            } else if (d.equals(d18NightBoundaryOt)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(23, 0), 600, 120));
            } else if (d.equals(d21EarlyOutHalfPay)) {
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(15, 0), 360, 0));
            } else {
                // 6 ngày thường còn lại: 24, 25, 28, 29, 30, 31
                attendances.add(workedAttendance(attId++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));
            }
        }

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(exceptions);
        when(userRepository.findAll()).thenReturn(List.of(employee));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(activeProfile(500L, employee.getId(), LocalDate.of(2025, 1, 1), null)));
        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), any())).thenReturn(attendances);
        when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(requests);

        when(attendanceService.calculateApprovedOvertimeMinutes(any(), any(), any(), any(), any()))
                .thenAnswer(inv -> approvedOtByDate.getOrDefault(((Date) inv.getArgument(2)).toLocalDate(), 0));
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenAnswer(inv -> {
            LocalDateTime in = inv.getArgument(0);
            LocalDateTime out = inv.getArgument(1);
            Shift s = inv.getArgument(2);
            User u = inv.getArgument(3);
            LocalDate wd = ((Date) inv.getArgument(4)).toLocalDate();
            EffectiveDayRuleService.EffectiveDayRule rule = effectiveDayRuleService.resolve(u, wd, s);
            int regular = effectiveDayRuleService.calculateRegularWorkedMinutes(wd, in, out, s, rule);
            return regular + approvedOtByDate.getOrDefault(wd, 0);
        });

        // Kiểm chứng trực tiếp OvertimeSnapshotService.capture() -> xác nhận BUG #1 đã sửa triệt để
        List<OvertimeSnapshotService.Slice> capturedSlices = overtimeSnapshotService.capture(
                ym.atDay(1), ym.atEndOfMonth(), attendances, requests);
        assertThat(capturedSlices).hasSize(4); // 12/07 (1), 14/07 (1), 18/07 (2: DAY + NIGHT)

        OvertimeSnapshotService.Slice makeupSatSlice = capturedSlices.stream()
                .filter(s -> s.workDate().equals(d12MakeupSatOt)).findFirst().orElseThrow();
        assertThat(makeupSatSlice.dayType()).isEqualTo("WORKDAY");
        assertThat(makeupSatSlice.timeBand()).isEqualTo("DAY");
        assertThat(makeupSatSlice.policyId()).isEqualTo(11L); // 150% WORKDAY/DAY, KHÔNG nhầm REST_DAY!
        assertThat(makeupSatSlice.minutes()).isEqualTo(120);

        OvertimeSnapshotService.Slice danangHolidaySlice = capturedSlices.stream()
                .filter(s -> s.workDate().equals(d14DanangHolOt)).findFirst().orElseThrow();
        assertThat(danangHolidaySlice.dayType()).isEqualTo("HOLIDAY");
        assertThat(danangHolidaySlice.timeBand()).isEqualTo("DAY");
        assertThat(danangHolidaySlice.policyId()).isEqualTo(31L); // 300% HOLIDAY/DAY, KHÔNG nhầm WORKDAY!
        assertThat(danangHolidaySlice.minutes()).isEqualTo(240);

        List<OvertimeSnapshotService.Slice> nightBoundarySlices = capturedSlices.stream()
                .filter(s -> s.workDate().equals(d18NightBoundaryOt)).toList();
        assertThat(nightBoundarySlices).hasSize(2);
        assertThat(nightBoundarySlices.get(0).timeBand()).isEqualTo("DAY");
        assertThat(nightBoundarySlices.get(0).minutes()).isEqualTo(60);
        assertThat(nightBoundarySlices.get(1).timeBand()).isEqualTo("NIGHT");
        assertThat(nightBoundarySlices.get(1).minutes()).isEqualTo(60);

        // Chạy snapshot cả tháng
        snapshotService.snapshot(77L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetLine>> monthlyCaptor = ArgumentCaptor.forClass(List.class);
        verify(lineRepository).saveAll(monthlyCaptor.capture());

        Map<LocalDate, TimesheetDailyLine> byDate = dailyCaptor.getValue().stream()
                .collect(Collectors.toMap(TimesheetDailyLine::getWorkDate, Function.identity()));
        assertThat(byDate).hasSize(31);

        // Kiểm chứng từng ngày đặc biệt
        assertDay(byDate.get(d01Normal),          "8.00", "8.00", "0.00", "0.00",  0,  0, "WORKED");
        assertDay(byDate.get(d02LateAndEarly),    "8.00", "7.25", "0.75", "0.00", 30, 15, "WORKED");
        assertDay(byDate.get(d03EarlyOutOnTime),  "8.00", "8.00", "0.00", "0.00",  0,  0, "WORKED");
        assertDay(byDate.get(d04EarlyOutLate),    "8.00", "7.50", "0.50", "0.00", 30,  0, "WORKED");
        assertDay(byDate.get(d07EarlyOutClamp),   "8.00", "8.00", "0.00", "0.00",  0,  0, "WORKED");
        assertDay(byDate.get(d08EarlyOutAbsent),  "8.00", "0.00", "8.00", "0.00",  0,  0, "ABSENT");
        assertDay(byDate.get(d09StormLateStart),  "8.00", "7.67", "0.33", "0.00",  0,  0, "WORKED");
        assertDay(byDate.get(d10HalfDayMorning),  "8.00", "8.00", "0.00", "0.00",  0,  0, "WORKED");
        assertDay(byDate.get(d11StopWork70),      "8.00", "5.60", "2.40", "0.00",  0,  0, "EXCUSED_STOP_WORK");
        assertDay(byDate.get(d12MakeupSatOt),     "8.00", "8.00", "0.00", "2.00",  0,  0, "WORKED");
        assertDay(byDate.get(d14DanangHolOt),     "0.00", "0.00", "0.00", "4.00",  0,  0, "WORKED");
        assertDay(byDate.get(d15CompOff),         "0.00", "0.00", "0.00", "0.00",  0,  0, "REST");
        assertDay(byDate.get(d16PaidAnnual),      "8.00", "8.00", "0.00", "0.00",  0,  0, "PAID_LEAVE");
        assertDay(byDate.get(d17UnpaidLeave),     "8.00", "0.00", "8.00", "0.00",  0,  0, "UNPAID_LEAVE");
        assertDay(byDate.get(d18NightBoundaryOt), "8.00", "8.00", "0.00", "2.00",  0,  0, "WORKED");
        assertDay(byDate.get(d21EarlyOutHalfPay), "8.00", "7.00", "1.00", "0.00",  0,  0, "WORKED");
        assertDay(byDate.get(d22PaidPersonal),    "8.00", "8.00", "0.00", "0.00",  0,  0, "PAID_PERSONAL_LEAVE");
        assertDay(byDate.get(d23SocialIns75),     "8.00", "6.00", "2.00", "0.00",  0,  0, "SOCIAL_INSURANCE_LEAVE");

        // Kiểm chứng tổng hợp tháng TimesheetLine
        TimesheetLine monthly = monthlyCaptor.getValue().get(0);
        assertThat(monthly.getNominalWorkdays()).isEqualTo(22);
        assertThat(monthly.getStandardHours()).isEqualByComparingTo("176.00");
        // So với bản 14 case (156.02): 21/07 giảm 1.00h (7.00 vs 8.00), 23/07 giảm 2.00h (6.00 vs 8.00) -> 153.02h
        assertThat(monthly.getPaidHours()).isEqualByComparingTo("153.02");
        assertThat(monthly.getUnpaidHours()).isEqualByComparingTo("22.98");
        assertThat(monthly.getPaidHours().add(monthly.getUnpaidHours()))
                .isEqualByComparingTo(monthly.getStandardHours());
        assertThat(monthly.getLateMinutes()).isEqualTo(60);
        assertThat(monthly.getEarlyMinutes()).isEqualTo(15);
        assertThat(monthly.getLeaveDays()).isEqualByComparingTo("2"); // PAID_ANNUAL + PAID_PERSONAL
        assertThat(monthly.getUnpaidLeaveWorkdays()).isEqualTo(1);
        assertThat(monthly.getOtHours()).isEqualByComparingTo("8.00"); // 2h (12/07) + 4h (14/07) + 2h (18/07)

        // Kiểm chứng công thức lương cơ bản + lương OT (22,000,000 / 22 ngày = 1,000,000/ngày = 125,000/giờ)
        BigDecimal contractBase = new BigDecimal("22000000");
        BigDecimal baseSalary = BigDecimal.ZERO;
        for (TimesheetDailyLine day : dailyCaptor.getValue()) {
            if (day.getStandardHours().signum() <= 0 || day.getPaidHours().signum() <= 0) continue;
            BigDecimal paidFraction = day.getPaidHours().divide(day.getStandardHours(), 8, RoundingMode.HALF_UP);
            baseSalary = baseSalary.add(contractBase.multiply(paidFraction)
                    .divide(BigDecimal.valueOf(monthly.getNominalWorkdays()), 2, RoundingMode.HALF_UP));
        }
        // 19,502,500 - 125,000 (21/07 thiếu 1h) - 250,000 (23/07 BHXH 75% thiếu 2h) = 19,127,500 VND
        assertThat(baseSalary).isEqualByComparingTo("19127500.00");

        // Lương OT: 125,000/h * (2h*1.5 [T7 bù] + 4h*3.0 [lễ ĐN] + 1h*1.5 [DAY] + 1h*2.0 [NIGHT]) = 125,000 * 18.5 = 2,312,500 VND
        BigDecimal hourlyRate = contractBase.divide(BigDecimal.valueOf(monthly.getNominalWorkdays() * 8L), 2, RoundingMode.HALF_UP);
        BigDecimal otPay = BigDecimal.ZERO;
        for (OvertimeSnapshotService.Slice s : capturedSlices) {
            BigDecimal mult = switch ((int) s.policyId()) {
                case 31 -> new BigDecimal("3.00");
                case 12 -> new BigDecimal("2.00");
                default -> new BigDecimal("1.50");
            };
            BigDecimal sliceHours = BigDecimal.valueOf(s.minutes()).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
            otPay = otPay.add(hourlyRate.multiply(sliceHours).multiply(mult));
        }
        assertThat(otPay).isEqualByComparingTo("2312500.00");

        // Kiểm chứng đồng bộ trên TimesheetDraftService.preview() -> xác nhận BUG #2 đã sửa (14/07 hiện đủ 4.00h OT!)
        TimesheetPeriod period = TimesheetPeriod.builder()
                .id(77L).month(ym.getMonthValue()).year(ym.getYear()).currentRevision(1).build();
        TimesheetDepartmentDraftDTO draft = draftService.preview(period, engDept.getId());
        Map<LocalDate, TimesheetDepartmentDraftDTO.DailyLine> draftByDate = draft.dailyLines().stream()
                .collect(Collectors.toMap(TimesheetDepartmentDraftDTO.DailyLine::workDate, Function.identity()));

        assertThat(draftByDate.get(d11StopWork70).recordedHours()).isEqualByComparingTo("5.60");
        assertThat(draftByDate.get(d12MakeupSatOt).overtimeHours()).isEqualByComparingTo("2.00");
        assertThat(draftByDate.get(d14DanangHolOt).scheduledHours()).isEqualByComparingTo("0.00");
        assertThat(draftByDate.get(d14DanangHolOt).overtimeHours()).isEqualByComparingTo("4.00");
        assertThat(draftByDate.get(d18NightBoundaryOt).overtimeHours()).isEqualByComparingTo("2.00");
        assertThat(draftByDate.get(d21EarlyOutHalfPay).recordedHours()).isEqualByComparingTo("7.00");
    }

    @Test
    @DisplayName("2. Bảng công trọn tháng cho nhân viên CA ĐÊM (22:00-06:00): bỏ qua override giờ ngày 15:00, tôn trọng waiveLate ca đêm, ngừng việc 70% & ngày lễ")
    void fullMonthNightShift_protectsOvernightWindowAndAppliesNightRules() {
        YearMonth ym = YearMonth.of(2025, 7);
        User nightWorker = User.builder().id(2001L).fullName("Trần Ca Đêm").branch(hanoiBranch).departmentEntity(opsDept).build();

        LocalDate d03DaytimeEarlyOut = LocalDate.of(2025, 7, 3);  // Ngoại lệ về sớm 15:00 toàn công ty -> ca đêm phải BỎ QUA
        LocalDate d10NightWaiveLate  = LocalDate.of(2025, 7, 10); // Ngoại lệ riêng ca đêm miễn phạt đi muộn
        LocalDate d11StopWork70      = LocalDate.of(2025, 7, 11); // Ngừng việc hưởng 70%
        LocalDate d14Holiday         = LocalDate.of(2025, 7, 14); // Nghỉ lễ

        List<CalendarException> exceptions = List.of(
                CalendarException.builder()
                        .id(201L).title("Về sớm 15:00 toàn công ty")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(d03DaytimeEarlyOut).endDate(d03DaytimeEarlyOut)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideEndTime(LocalTime.of(15, 0))
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(202L).title("Ca đêm miễn phạt đi muộn")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .shiftId(nightShift.getId())
                        .startDate(d10NightWaiveLate).endDate(d10NightWaiveLate)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .waiveLate(true)
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(203L).title("Ngừng việc hưởng 70%")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                        .startDate(d11StopWork70).endDate(d11StopWork70)
                        .isWorkingDay(false).countsInNominalWorkdays(true)
                        .excusePayRate(new BigDecimal("0.70")).otDayType("REST_DAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(204L).title("Nghỉ lễ")
                        .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                        .startDate(d14Holiday).endDate(d14Holiday)
                        .isWorkingDay(false).countsInNominalWorkdays(false)
                        .excusePayRate(new BigDecimal("1.00")).otDayType("HOLIDAY")
                        .status(AccountStatus.ACTIVE).build()
        );

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long schedId = 1;
        long attId = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            schedules.add(UserShiftSchedule.builder().id(schedId++).user(nightWorker).department(opsDept)
                    .shift(nightShift).scheduleDate(Date.valueOf(d)).build());
            if (d.equals(d11StopWork70) || d.equals(d14Holiday)) continue;

            if (d.equals(d03DaytimeEarlyOut)) {
                // Về sớm 30p (22:00 -> 05:30 hôm sau) -> chứng minh ca đêm KHÔNG bị ăn overrideEnd=15:00
                attendances.add(overnightAttendance(attId++, nightWorker, nightShift, d, LocalTime.of(22, 0), LocalTime.of(5, 30), 450));
            } else if (d.equals(d10NightWaiveLate)) {
                // Đi muộn 45p (22:45 -> 06:00 hôm sau) nhưng waiveLate=true -> late=0, paid=7.25h
                attendances.add(overnightAttendance(attId++, nightWorker, nightShift, d, LocalTime.of(22, 45), LocalTime.of(6, 0), 435));
            } else {
                attendances.add(overnightAttendance(attId++, nightWorker, nightShift, d, LocalTime.of(22, 0), LocalTime.of(6, 0), 480));
            }
        }

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(exceptions);
        when(userRepository.findAll()).thenReturn(List.of(nightWorker));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(activeProfile(600L, nightWorker.getId(), LocalDate.of(2025, 1, 1), null)));
        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of());
        when(attendanceService.calculateApprovedOvertimeMinutes(any(), any(), any(), any(), any())).thenReturn(0);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenAnswer(inv -> {
            LocalDateTime in = inv.getArgument(0);
            LocalDateTime out = inv.getArgument(1);
            Shift s = inv.getArgument(2);
            User u = inv.getArgument(3);
            LocalDate wd = ((Date) inv.getArgument(4)).toLocalDate();
            EffectiveDayRuleService.EffectiveDayRule rule = effectiveDayRuleService.resolve(u, wd, s);
            return effectiveDayRuleService.calculateRegularWorkedMinutes(wd, in, out, s, rule);
        });

        snapshotService.snapshot(88L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetLine>> monthlyCaptor = ArgumentCaptor.forClass(List.class);
        verify(lineRepository).saveAll(monthlyCaptor.capture());

        Map<LocalDate, TimesheetDailyLine> byDate = dailyCaptor.getValue().stream()
                .collect(Collectors.toMap(TimesheetDailyLine::getWorkDate, Function.identity()));

        assertDay(byDate.get(d03DaytimeEarlyOut), "8.00", "7.50", "0.50", "0.00", 0, 30, "WORKED");
        assertDay(byDate.get(d10NightWaiveLate),  "8.00", "7.25", "0.75", "0.00", 0,  0, "WORKED");
        assertDay(byDate.get(d11StopWork70),      "8.00", "5.60", "2.40", "0.00", 0,  0, "EXCUSED_STOP_WORK");
        assertDay(byDate.get(d14Holiday),         "0.00", "0.00", "0.00", "0.00", 0,  0, "HOLIDAY");

        TimesheetLine monthly = monthlyCaptor.getValue().get(0);
        assertThat(monthly.getNominalWorkdays()).isEqualTo(22); // 23 - 1 lễ
        assertThat(monthly.getStandardHours()).isEqualByComparingTo("176.00");
        assertThat(monthly.getLateMinutes()).isZero();
        assertThat(monthly.getEarlyMinutes()).isEqualTo(30);
    }

    @Test
    @DisplayName("3. Đa nhân viên cùng kỳ công: độ đặc hiệu (company < branch < dept), provenance hash khác nhau, và vào làm/nghỉ việc giữa tháng")
    void multiEmployeeSpecificityAndMidMonthEmploymentBounds() {
        YearMonth ym = YearMonth.of(2025, 7);
        LocalDate specialDay = LocalDate.of(2025, 7, 15); // Thứ 3

        User hanoiUser = User.builder().id(3001L).fullName("NV Hà Nội").branch(hanoiBranch).departmentEntity(opsDept).build();
        User danangOpsUser = User.builder().id(3002L).fullName("NV Đà Nẵng VH").branch(danangBranch).departmentEntity(opsDept).build();
        User danangEngUser = User.builder().id(3003L).fullName("NV Đà Nẵng KT").branch(danangBranch).departmentEntity(engDept).build();
        User midMonthJoiner = User.builder().id(3004L).fullName("NV Vào giữa tháng").branch(hanoiBranch).departmentEntity(engDept).build();
        User midMonthLeaver = User.builder().id(3005L).fullName("NV Nghỉ giữa tháng").branch(hanoiBranch).departmentEntity(engDept).build();

        // 3 mức độ đặc hiệu trên cùng ngày 15/07: Toàn công ty (score 0) < Chi nhánh Đà Nẵng (score 1) < Phòng Kỹ thuật Đà Nẵng (score 3)
        List<CalendarException> exceptions = List.of(
                CalendarException.builder()
                        .id(301L).title("Toàn công ty về sớm 16:00")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(specialDay).endDate(specialDay)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideEndTime(LocalTime.of(16, 0))
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(302L).title("Đà Nẵng nghỉ lễ địa phương")
                        .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                        .branchId(danangBranch.getId())
                        .startDate(specialDay).endDate(specialDay)
                        .isWorkingDay(false).countsInNominalWorkdays(false)
                        .excusePayRate(new BigDecimal("1.00")).otDayType("HOLIDAY")
                        .status(AccountStatus.ACTIVE).build(),
                CalendarException.builder()
                        .id(303L).title("Phòng Kỹ thuật Đà Nẵng trực nửa ca sáng")
                        .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .branchId(danangBranch.getId()).departmentId(engDept.getId())
                        .startDate(specialDay).endDate(specialDay)
                        .isWorkingDay(true).countsInNominalWorkdays(true)
                        .overrideStartTime(LocalTime.of(8, 0)).overrideEndTime(LocalTime.of(12, 0))
                        .excusePayRate(new BigDecimal("1.00")).otDayType("WORKDAY")
                        .status(AccountStatus.ACTIVE).build()
        );

        List<User> allUsers = List.of(hanoiUser, danangOpsUser, danangEngUser, midMonthJoiner, midMonthLeaver);
        LocalDate joinDate = LocalDate.of(2025, 7, 21); // Chỉ làm 9 ngày cuối tháng (21..25, 28..31)
        LocalDate leaveDate = LocalDate.of(2025, 7, 11); // Chỉ làm 9 ngày đầu tháng (1..4, 7..11)

        List<EmploymentProfile> profiles = List.of(
                activeProfile(701L, hanoiUser.getId(), LocalDate.of(2025, 1, 1), null),
                activeProfile(702L, danangOpsUser.getId(), LocalDate.of(2025, 1, 1), null),
                activeProfile(703L, danangEngUser.getId(), LocalDate.of(2025, 1, 1), null),
                activeProfile(704L, midMonthJoiner.getId(), joinDate, null),
                activeProfile(705L, midMonthLeaver.getId(), LocalDate.of(2025, 1, 1), leaveDate)
        );

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long schedId = 1;
        long attId = 1;

        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;

            // Hà Nội: 15/07 về sớm 16:00
            schedules.add(UserShiftSchedule.builder().id(schedId++).user(hanoiUser).department(opsDept).shift(officeShift).scheduleDate(Date.valueOf(d)).build());
            attendances.add(d.equals(specialDay)
                    ? workedAttendance(attId++, hanoiUser, officeShift, d, LocalTime.of(8, 0), LocalTime.of(16, 0), 420, 0)
                    : workedAttendance(attId++, hanoiUser, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));

            // Đà Nẵng Vận hành: 15/07 nghỉ lễ địa phương
            schedules.add(UserShiftSchedule.builder().id(schedId++).user(danangOpsUser).department(opsDept).shift(officeShift).scheduleDate(Date.valueOf(d)).build());
            if (!d.equals(specialDay)) {
                attendances.add(workedAttendance(attId++, danangOpsUser, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));
            }

            // Đà Nẵng Kỹ thuật: 15/07 trực nửa ca sáng 08:00-12:00 (độ đặc hiệu +3 thắng +1)
            schedules.add(UserShiftSchedule.builder().id(schedId++).user(danangEngUser).department(engDept).shift(officeShift).scheduleDate(Date.valueOf(d)).build());
            attendances.add(d.equals(specialDay)
                    ? workedAttendance(attId++, danangEngUser, officeShift, d, LocalTime.of(8, 0), LocalTime.of(12, 0), 240, 0)
                    : workedAttendance(attId++, danangEngUser, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));

            // Vào làm giữa tháng (chỉ tạo lịch & công từ 21/07)
            if (!d.isBefore(joinDate)) {
                schedules.add(UserShiftSchedule.builder().id(schedId++).user(midMonthJoiner).department(engDept).shift(officeShift).scheduleDate(Date.valueOf(d)).build());
                attendances.add(workedAttendance(attId++, midMonthJoiner, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));
            }

            // Nghỉ việc giữa tháng (chỉ tạo lịch & công đến 11/07)
            if (!d.isAfter(leaveDate)) {
                schedules.add(UserShiftSchedule.builder().id(schedId++).user(midMonthLeaver).department(engDept).shift(officeShift).scheduleDate(Date.valueOf(d)).build());
                attendances.add(workedAttendance(attId++, midMonthLeaver, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));
            }
        }

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(exceptions);
        when(userRepository.findAll()).thenReturn(allUsers);
        when(employmentProfileRepository.findAll()).thenReturn(profiles);
        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of());
        when(attendanceService.calculateApprovedOvertimeMinutes(any(), any(), any(), any(), any())).thenReturn(0);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenAnswer(inv -> {
            LocalDateTime in = inv.getArgument(0);
            LocalDateTime out = inv.getArgument(1);
            Shift s = inv.getArgument(2);
            User u = inv.getArgument(3);
            LocalDate wd = ((Date) inv.getArgument(4)).toLocalDate();
            EffectiveDayRuleService.EffectiveDayRule rule = effectiveDayRuleService.resolve(u, wd, s);
            return effectiveDayRuleService.calculateRegularWorkedMinutes(wd, in, out, s, rule);
        });

        snapshotService.snapshot(99L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetLine>> monthlyCaptor = ArgumentCaptor.forClass(List.class);
        verify(lineRepository).saveAll(monthlyCaptor.capture());

        Map<Long, TimesheetLine> monthlyByUser = monthlyCaptor.getValue().stream()
                .collect(Collectors.toMap(TimesheetLine::getUserId, Function.identity()));

        assertThat(monthlyByUser.get(hanoiUser.getId()).getNominalWorkdays()).isEqualTo(23);
        assertThat(monthlyByUser.get(danangOpsUser.getId()).getNominalWorkdays()).isEqualTo(22);
        assertThat(monthlyByUser.get(danangEngUser.getId()).getNominalWorkdays()).isEqualTo(23);
        assertThat(monthlyByUser.get(midMonthJoiner.getId()).getStandardHours()).isEqualByComparingTo("72.00"); // 9 ngày
        assertThat(monthlyByUser.get(midMonthJoiner.getId()).getPaidHours()).isEqualByComparingTo("72.00");
        assertThat(monthlyByUser.get(midMonthLeaver.getId()).getStandardHours()).isEqualByComparingTo("72.00"); // 9 ngày
        assertThat(monthlyByUser.get(midMonthLeaver.getId()).getPaidHours()).isEqualByComparingTo("72.00");

        // Provenance hash ngày 15/07 phải khác nhau giữa 3 nhóm nhân viên có 3 rule khác nhau
        String hashHanoi = findRow(dailyCaptor.getValue(), hanoiUser.getId(), specialDay).getCalendarSnapshotSha256();
        String hashDanangOps = findRow(dailyCaptor.getValue(), danangOpsUser.getId(), specialDay).getCalendarSnapshotSha256();
        String hashDanangEng = findRow(dailyCaptor.getValue(), danangEngUser.getId(), specialDay).getCalendarSnapshotSha256();
        assertThat(hashHanoi).isNotEqualTo(hashDanangOps);
        assertThat(hashDanangOps).isNotEqualTo(hashDanangEng);
        assertThat(hashHanoi).isNotEqualTo(hashDanangEng);
    }

    @Test
    @DisplayName("4. Guardrails âm tính: chặn chấm công ngày lễ không có đơn OT, xung đột đơn nghỉ, và thiếu chấm công ngày thường")
    void negativeGuardrails_blockUnapprovedHolidayAttendanceLeaveConflictAndMissingAttendance() {
        YearMonth ym = YearMonth.of(2025, 7);
        LocalDate holidayDate = LocalDate.of(2025, 7, 14);
        LocalDate normalDate = LocalDate.of(2025, 7, 1);

        CalendarException holiday = CalendarException.builder()
                .id(401L).title("Nghỉ lễ")
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(holidayDate).endDate(holidayDate)
                .isWorkingDay(false).countsInNominalWorkdays(false)
                .otDayType("HOLIDAY").status(AccountStatus.ACTIVE).build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(holiday));
        when(userRepository.findAll()).thenReturn(List.of(employee));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(activeProfile(801L, employee.getId(), LocalDate.of(2025, 1, 1), null)));
        when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of());

        List<UserShiftSchedule> fullSchedules = new ArrayList<>();
        List<Attendance> fullAttendances = new ArrayList<>();
        long sid = 1;
        long aid = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            fullSchedules.add(UserShiftSchedule.builder().id(sid++).user(employee).department(engDept).shift(officeShift).scheduleDate(Date.valueOf(d)).build());
            if (!d.equals(holidayDate)) {
                fullAttendances.add(workedAttendance(aid++, employee, officeShift, d, LocalTime.of(8, 0), LocalTime.of(17, 0), 480, 0));
            }
        }

        // Case 4A: Chấm công vào ngày lễ nhưng KHÔNG có đơn OT -> phải ném AppException
        List<Attendance> withUnapprovedHolidayAtt = new ArrayList<>(fullAttendances);
        withUnapprovedHolidayAtt.add(workedAttendance(999L, employee, officeShift, holidayDate, LocalTime.of(8, 0), LocalTime.of(12, 0), 240, 0));
        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(fullSchedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(withUnapprovedHolidayAtt);
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenReturn(480);
        when(attendanceService.calculateApprovedOvertimeMinutes(any(), any(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> snapshotService.snapshot(101L, 1, ym.getMonthValue(), ym.getYear()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("ngày nghỉ/lễ");

        // Case 4B: Thiếu chấm công vào ngày làm việc bình thường (01/07) -> phải ném AppException
        List<Attendance> missingNormalDayAtt = fullAttendances.stream()
                .filter(a -> !a.getDate().toLocalDate().equals(normalDate)).toList();
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(missingNormalDayAtt);

        assertThatThrownBy(() -> snapshotService.snapshot(102L, 1, ym.getMonthValue(), ym.getYear()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Chưa đối soát chấm công");

        // Case 4C: Có đơn nghỉ phép đã duyệt ngày 01/07 nhưng vẫn có bản ghi chấm công ON_TIME -> phải ném AppException
        EmployeeRequest conflictingLeave = leaveRequest(9500L, employee, normalDate, "PAID_ANNUAL", "{}");
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(fullAttendances);
        when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of(conflictingLeave));

        assertThatThrownBy(() -> snapshotService.snapshot(103L, 1, ym.getMonthValue(), ym.getYear()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("xung đột");
    }

    private void assertDay(TimesheetDailyLine line,
                           String expectedStandard,
                           String expectedPaid,
                           String expectedUnpaid,
                           String expectedOt,
                           int expectedLate,
                           int expectedEarly,
                           String expectedStatus) {
        assertThat(line).isNotNull();
        assertThat(line.getStandardHours()).as("standard %s", line.getWorkDate()).isEqualByComparingTo(expectedStandard);
        assertThat(line.getPaidHours()).as("paid %s", line.getWorkDate()).isEqualByComparingTo(expectedPaid);
        assertThat(line.getUnpaidHours()).as("unpaid %s", line.getWorkDate()).isEqualByComparingTo(expectedUnpaid);
        assertThat(line.getOvertimeHours()).as("ot %s", line.getWorkDate()).isEqualByComparingTo(expectedOt);
        assertThat(line.getLateMinutes()).as("late %s", line.getWorkDate()).isEqualTo(expectedLate);
        assertThat(line.getEarlyMinutes()).as("early %s", line.getWorkDate()).isEqualTo(expectedEarly);
        assertThat(line.getSourceStatus()).as("status %s", line.getWorkDate()).isEqualTo(expectedStatus);
    }

    private EmploymentProfile activeProfile(Long id, Long userId, LocalDate start, LocalDate end) {
        return EmploymentProfile.builder()
                .id(id)
                .userId(userId)
                .employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(start)
                .endDate(end)
                .build();
    }

    private Attendance workedAttendance(long id, User user, Shift shift, LocalDate date,
                                        LocalTime in, LocalTime out, int workedMinutes, int otMinutes) {
        return Attendance.builder()
                .id(id)
                .user(user)
                .shift(shift)
                .date(Date.valueOf(date))
                .checkInTime(Timestamp.valueOf(date.atTime(in)))
                .checkOutTime(Timestamp.valueOf(date.atTime(out)))
                .workedMinutes(workedMinutes)
                .overtimeMinutes(otMinutes)
                .status(AttendanceStatus.ON_TIME)
                .build();
    }

    private Attendance overnightAttendance(long id, User user, Shift shift, LocalDate date,
                                           LocalTime in, LocalTime outNextDay, int workedMinutes) {
        return Attendance.builder()
                .id(id)
                .user(user)
                .shift(shift)
                .date(Date.valueOf(date))
                .checkInTime(Timestamp.valueOf(date.atTime(in)))
                .checkOutTime(Timestamp.valueOf(date.plusDays(1).atTime(outNextDay)))
                .workedMinutes(workedMinutes)
                .overtimeMinutes(0)
                .status(AttendanceStatus.ON_TIME)
                .build();
    }

    private EmployeeRequest leaveRequest(long id, User user, LocalDate date, String payType, String payloadJson) {
        EmployeeRequest req = EmployeeRequest.builder()
                .id(id)
                .user(user)
                .requestType(EmployeeRequestType.LEAVE)
                .status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(date))
                .endDate(Date.valueOf(date))
                .payloadJson(payloadJson)
                .build();
        LeaveRequestDay day = new LeaveRequestDay();
        day.setId(id * 10);
        day.setLeaveRequest(req);
        day.setLeaveDate(date);
        day.setPayType(payType);
        day.setLeaveYear(date.getYear());
        req.setDays(List.of(day));
        return req;
    }

    private EmployeeRequest otRequest(long id, User user, LocalDate date, long shiftId, String startAt, String endAt) {
        return EmployeeRequest.builder()
                .id(id)
                .user(user)
                .requestType(EmployeeRequestType.OVERTIME)
                .status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(date))
                .endDate(Date.valueOf(date))
                .payloadJson(String.format("{\"otShiftId\":%d,\"otStartAt\":\"%s\",\"otEndAt\":\"%s\"}",
                        shiftId, startAt, endAt))
                .build();
    }

    private TimesheetDailyLine findRow(List<TimesheetDailyLine> rows, Long userId, LocalDate date) {
        return rows.stream()
                .filter(r -> r.getUserId().equals(userId) && r.getWorkDate().equals(date))
                .findFirst()
                .orElseThrow();
    }
}
