package com.attendance.module.attendance.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.EmploymentStatus;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetDailyLine;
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
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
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
import com.attendance.module.system.service.AnnouncementScheduleSyncService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử kiến trúc Non-Destructive Overlay & Reversible Reconciliation:
 * <ol>
 *   <li>Miễn trừ đơn nghỉ không ghi đè {@code payType}, lọc chặt theo phạm vi chi nhánh (Đà Nẵng không chạm Hà Nội).</li>
 *   <li>Ngày lễ / nghỉ hoán đổi có bản ghi giả {@code Attendance(APPROVED_LEAVE)} cũ + {@code countsAgainstPeriod=false}
 *       không bị chặn chốt công và không làm hỏng bản nháp.</li>
 *   <li>Ngày ngừng việc 70% với {@code exemptAnnualLeave=false}: giữ 100% cho người đã xin {@code PAID_ANNUAL},
 *       nhưng nâng người xin {@code UNPAID} (0%) lên 70% ({@code EXCUSED_STOP_WORK}, {@code unpaidLeaveWorkday=false}).</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
class NonDestructiveOverlayReconciliationTest {

    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private ContractSalaryVersionRepository salaryVersionRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private CalendarExceptionRepository calendarExceptionRepository;
    @Mock private LeaveRequestDayRepository leaveRequestDayRepository;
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
    private AnnouncementScheduleSyncService syncService;

    private Shift officeShift;
    private Branch hanoiBranch;
    private Branch danangBranch;
    private Department engDept;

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

        syncService = new AnnouncementScheduleSyncService(calendarExceptionRepository, jdbc);
        ReflectionTestUtils.setField(syncService, "leaveRequestDayRepository", leaveRequestDayRepository);

        officeShift = Shift.builder()
                .id(1L).shiftCode("HC").shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0)).breakEndTime(LocalTime.of(13, 0))
                .breakDurationMinutes(60).isOvernight(false).status(AccountStatus.ACTIVE).build();

        hanoiBranch = Branch.builder().id(1L).branchName("Hà Nội").build();
        danangBranch = Branch.builder().id(2L).branchName("Đà Nẵng").build();
        engDept = Department.builder().id(10L).departmentName("Kỹ thuật").build();

        lenient().when(dailyRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(lineRepository.findByPeriodIdAndRevisionNumber(anyLong(), anyInt())).thenReturn(List.of());
        lenient().when(salaryVersionRepository.findAll()).thenReturn(List.of());
        lenient().when(employeeRequestRepository.findByRequestTypeAndStatusAndStartDateBetween(any(), any(), any(), any()))
                .thenReturn(List.of());
        lenient().when(attendanceService.calculateApprovedOvertimeMinutes(any(), any(), any(), any(), any())).thenReturn(0);
    }

    @Test
    @DisplayName("1. Khoanh vùng chi nhánh: Đà Nẵng ngừng việc (exemptAnnualLeave=true) chỉ miễn trừ phép Đà Nẵng, giữ nguyên payType gốc và không chạm phép Hà Nội")
    void branchScopedStopWorkExemptsOnlyTargetBranchAndPreservesPayType() {
        LocalDate stormDate = LocalDate.of(2025, 7, 11);
        User danangUser = User.builder().id(101L).fullName("NV Đà Nẵng").branch(danangBranch).departmentEntity(engDept).build();
        User hanoiUser = User.builder().id(102L).fullName("NV Hà Nội").branch(hanoiBranch).departmentEntity(engDept).build();

        EmployeeRequest danangReq = leaveRequest(901L, danangUser, stormDate, "PAID_ANNUAL", true);
        EmployeeRequest hanoiReq = leaveRequest(902L, hanoiUser, stormDate, "PAID_ANNUAL", true);
        LeaveRequestDay danangDay = danangReq.getDays().get(0);
        LeaveRequestDay hanoiDay = hanoiReq.getDays().get(0);

        CalendarException danangStorm = CalendarException.builder()
                .id(777L).title("Bão Đà Nẵng 100%")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .branchId(danangBranch.getId())
                .startDate(stormDate).endDate(stormDate)
                .isWorkingDay(false).countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("1.00")).exemptAnnualLeave(true)
                .otDayType("REST_DAY").status(AccountStatus.ACTIVE).build();

        when(leaveRequestDayRepository.findActiveDaysBetween(stormDate, stormDate))
                .thenReturn(List.of(danangDay, hanoiDay));

        syncService.reconcileSingleException(danangStorm, 1L);

        // Đà Nẵng: được miễn trừ phép, giữ nguyên payType gốc "PAID_ANNUAL", gắn exemptedByExceptionId=777
        assertThat(danangDay.getCountsAgainstPeriod()).isFalse();
        assertThat(danangDay.getExemptedByExceptionId()).isEqualTo(777L);
        assertThat(danangDay.getPayType()).isEqualTo("PAID_ANNUAL");

        // Hà Nội: KHÔNG bị ảnh hưởng
        assertThat(hanoiDay.getCountsAgainstPeriod()).isTrue();
        assertThat(hanoiDay.getExemptedByExceptionId()).isNull();
        assertThat(hanoiDay.getPayType()).isEqualTo("PAID_ANNUAL");
    }

    @Test
    @DisplayName("2. Ngày lễ ra sau khi đã duyệt phép (countsAgainstPeriod=false, có bản ghi giả APPROVED_LEAVE) -> chốt công KHÔNG bị chặn và tính đúng HOLIDAY")
    void exemptedLeaveWithStaleApprovedLeaveAttendanceDoesNotBlockSnapshot() {
        YearMonth ym = YearMonth.of(2025, 7);
        LocalDate holidayDate = LocalDate.of(2025, 7, 14);
        User user = User.builder().id(201L).fullName("NV Lễ Muộn").branch(danangBranch).departmentEntity(engDept).build();

        CalendarException holiday = CalendarException.builder()
                .id(801L).title("Nghỉ lễ bổ sung")
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(holidayDate).endDate(holidayDate)
                .isWorkingDay(false).countsInNominalWorkdays(false)
                .exemptAnnualLeave(true).otDayType("HOLIDAY").status(AccountStatus.ACTIVE).build();

        // Đơn nghỉ đã được duyệt từ trước, sau đó miễn trừ (countsAgainstPeriod=false) nhưng payType gốc vẫn là PAID_ANNUAL
        EmployeeRequest exemptedReq = leaveRequest(910L, user, holidayDate, "PAID_ANNUAL", false);
        exemptedReq.getDays().get(0).setExemptedByExceptionId(801L);

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long sid = 1, aid = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            schedules.add(UserShiftSchedule.builder().id(sid++).user(user).department(engDept)
                    .shift(officeShift).scheduleDate(Date.valueOf(d)).build());
            if (d.equals(holidayDate)) {
                // Bản ghi giả APPROVED_LEAVE còn nằm trong bảng attendances từ lúc duyệt đơn nghỉ!
                attendances.add(Attendance.builder().id(aid++).user(user).shift(officeShift)
                        .date(Date.valueOf(d)).status(AttendanceStatus.APPROVED_LEAVE).build());
            } else {
                attendances.add(workedAttendance(aid++, user, d));
            }
        }

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(holiday));
        when(userRepository.findAll()).thenReturn(List.of(user));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(activeProfile(1L, user.getId())));
        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of(exemptedReq));
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenReturn(480);

        snapshotService.snapshot(50L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());

        TimesheetDailyLine holidayRow = dailyCaptor.getValue().stream()
                .filter(r -> r.getWorkDate().equals(holidayDate)).findFirst().orElseThrow();
        assertThat(holidayRow.getStandardHours()).isEqualByComparingTo("0.00");
        assertThat(holidayRow.getPaidHours()).isEqualByComparingTo("0.00");
        assertThat(holidayRow.getSourceStatus()).isEqualTo("HOLIDAY");
    }

    @Test
    @DisplayName("3. Ngừng việc bão 70% với exemptAnnualLeave=false: người có PAID_ANNUAL giữ 100% (8.00h), người có UNPAID (0%) được nâng lên 70% (5.60h)")
    void stopWork70PercentWithoutExemptAnnualLeave_preservesPaidAnnualAndLiftsUnpaid() {
        YearMonth ym = YearMonth.of(2025, 7);
        LocalDate stormDate = LocalDate.of(2025, 7, 11);

        User paidLeaveUser = User.builder().id(301L).fullName("NV Phép Năm").branch(danangBranch).departmentEntity(engDept).build();
        User unpaidLeaveUser = User.builder().id(302L).fullName("NV Nghỉ Không Lương").branch(danangBranch).departmentEntity(engDept).build();

        CalendarException storm70NoExempt = CalendarException.builder()
                .id(802L).title("Ngừng việc bão 70% (không hoàn phép năm)")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .branchId(danangBranch.getId())
                .startDate(stormDate).endDate(stormDate)
                .isWorkingDay(false).countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70")).exemptAnnualLeave(false)
                .otDayType("REST_DAY").status(AccountStatus.ACTIVE).build();

        EmployeeRequest paidReq = leaveRequest(921L, paidLeaveUser, stormDate, "PAID_ANNUAL", true);
        EmployeeRequest unpaidReq = leaveRequest(922L, unpaidLeaveUser, stormDate, "UNPAID", true);

        List<UserShiftSchedule> schedules = new ArrayList<>();
        List<Attendance> attendances = new ArrayList<>();
        long sid = 1, aid = 1;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            schedules.add(UserShiftSchedule.builder().id(sid++).user(paidLeaveUser).department(engDept)
                    .shift(officeShift).scheduleDate(Date.valueOf(d)).build());
            schedules.add(UserShiftSchedule.builder().id(sid++).user(unpaidLeaveUser).department(engDept)
                    .shift(officeShift).scheduleDate(Date.valueOf(d)).build());
            if (d.equals(stormDate)) {
                attendances.add(Attendance.builder().id(aid++).user(paidLeaveUser).shift(officeShift)
                        .date(Date.valueOf(d)).status(AttendanceStatus.APPROVED_LEAVE).build());
                attendances.add(Attendance.builder().id(aid++).user(unpaidLeaveUser).shift(officeShift)
                        .date(Date.valueOf(d)).status(AttendanceStatus.APPROVED_LEAVE).build());
            } else {
                attendances.add(workedAttendance(aid++, paidLeaveUser, d));
                attendances.add(workedAttendance(aid++, unpaidLeaveUser, d));
            }
        }

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(storm70NoExempt));
        when(userRepository.findAll()).thenReturn(List.of(paidLeaveUser, unpaidLeaveUser));
        when(employmentProfileRepository.findAll()).thenReturn(List.of(
                activeProfile(10L, paidLeaveUser.getId()),
                activeProfile(11L, unpaidLeaveUser.getId())
        ));
        when(scheduleRepository.findByScheduleDateBetween(any(), any())).thenReturn(schedules);
        when(attendanceRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(attendances);
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), any())).thenReturn(attendances);
        when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of(paidReq, unpaidReq));
        when(attendanceService.calculateActualWorkingMinutes(any(), any(), any(), any(), any())).thenReturn(480);

        snapshotService.snapshot(60L, 1, ym.getMonthValue(), ym.getYear());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimesheetDailyLine>> dailyCaptor = ArgumentCaptor.forClass(List.class);
        verify(dailyRepository).saveAll(dailyCaptor.capture());

        TimesheetDailyLine paidUserStorm = dailyCaptor.getValue().stream()
                .filter(r -> r.getUserId().equals(paidLeaveUser.getId()) && r.getWorkDate().equals(stormDate))
                .findFirst().orElseThrow();
        assertThat(paidUserStorm.getStandardHours()).isEqualByComparingTo("8.00");
        assertThat(paidUserStorm.getPaidHours()).isEqualByComparingTo("8.00");
        assertThat(paidUserStorm.getSourceStatus()).isEqualTo("PAID_LEAVE");

        TimesheetDailyLine unpaidUserStorm = dailyCaptor.getValue().stream()
                .filter(r -> r.getUserId().equals(unpaidLeaveUser.getId()) && r.getWorkDate().equals(stormDate))
                .findFirst().orElseThrow();
        assertThat(unpaidUserStorm.getStandardHours()).isEqualByComparingTo("8.00");
        assertThat(unpaidUserStorm.getPaidHours()).isEqualByComparingTo("5.60");
        assertThat(unpaidUserStorm.getUnpaidLeaveWorkday()).isFalse();
        assertThat(unpaidUserStorm.getSourceStatus()).isEqualTo("EXCUSED_STOP_WORK");

        // Kiểm chứng đồng bộ trên TimesheetDraftService.preview()
        TimesheetPeriod period = TimesheetPeriod.builder().id(60L).month(7).year(2025).currentRevision(1).build();
        TimesheetDepartmentDraftDTO draft = draftService.preview(period, engDept.getId());
        TimesheetDepartmentDraftDTO.DailyLine draftPaid = draft.dailyLines().stream()
                .filter(l -> l.userId().equals(paidLeaveUser.getId()) && l.workDate().equals(stormDate))
                .findFirst().orElseThrow();
        TimesheetDepartmentDraftDTO.DailyLine draftUnpaid = draft.dailyLines().stream()
                .filter(l -> l.userId().equals(unpaidLeaveUser.getId()) && l.workDate().equals(stormDate))
                .findFirst().orElseThrow();
        assertThat(draftPaid.recordedHours()).isEqualByComparingTo("8.00");
        assertThat(draftUnpaid.recordedHours()).isEqualByComparingTo("5.60");
    }

    private EmploymentProfile activeProfile(Long id, Long userId) {
        return EmploymentProfile.builder()
                .id(id).userId(userId).employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(LocalDate.of(2025, 1, 1)).build();
    }

    private Attendance workedAttendance(long id, User user, LocalDate date) {
        return Attendance.builder()
                .id(id).user(user).shift(officeShift).date(Date.valueOf(date))
                .checkInTime(Timestamp.valueOf(LocalDateTime.of(date, LocalTime.of(8, 0))))
                .checkOutTime(Timestamp.valueOf(LocalDateTime.of(date, LocalTime.of(17, 0))))
                .workedMinutes(480).overtimeMinutes(0).status(AttendanceStatus.ON_TIME).build();
    }

    private EmployeeRequest leaveRequest(long id, User user, LocalDate date, String payType, boolean countsAgainstPeriod) {
        EmployeeRequest req = EmployeeRequest.builder()
                .id(id).user(user).requestType(EmployeeRequestType.LEAVE).status(ApprovalStatus.APPROVED)
                .startDate(Date.valueOf(date)).endDate(Date.valueOf(date)).payloadJson("{}").build();
        LeaveRequestDay day = new LeaveRequestDay();
        day.setId(id * 10);
        day.setLeaveRequest(req);
        day.setLeaveDate(date);
        day.setPayType(payType);
        day.setLeaveYear(date.getYear());
        day.setCountsAgainstPeriod(countsAgainstPeriod);
        req.setDays(List.of(day));
        return req;
    }
}
