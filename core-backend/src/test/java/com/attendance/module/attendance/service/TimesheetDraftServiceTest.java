package com.attendance.module.attendance.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimesheetDraftServiceTest {
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private UserRepository userRepository;
    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private CalendarExceptionRepository calendarExceptionRepository;
    @Mock private WorkingDayService workingDayService;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private ShiftRepository shiftRepository;
    private TimesheetDraftService draftService;

    @BeforeEach
    void setUp() {
        EffectiveDayRuleService effectiveDayRuleService = new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);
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
        lenient().when(employmentProfileRepository.findAll()).thenReturn(List.of());
        lenient().when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());
        lenient().when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
        lenient().when(workingDayService.isEffectiveWorkingDay(any(LocalDate.class))).thenReturn(true);
        lenient().when(employeeRequestRepository.findOverlappingPeriod(any(), any(), any())).thenReturn(List.of());
    }

    @Test
    void previewCountsOnlyDepartmentSchedulesAndLeavesSourcesUnchanged() {
        YearMonth month = YearMonth.of(2020, 10);
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        Department visible = Department.builder().id(11L).build();
        Department hidden = Department.builder().id(22L).build();
        User employee = User.builder().id(101L).fullName("Nhân viên A").departmentEntity(visible).build();
        User otherEmployee = User.builder().id(202L).fullName("Nhân viên B").departmentEntity(hidden).build();
        Shift shift = Shift.builder().id(8L).shiftName("Ca hành chính").startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(18, 0)).breakDurationMinutes(60).build();
        TimesheetPeriod period = TimesheetPeriod.builder().id(7L).month(month.getMonthValue())
                .year(month.getYear()).currentRevision(2).build();

        when(scheduleRepository.findByScheduleDateBetween(Date.valueOf(first), Date.valueOf(last)))
                .thenReturn(List.of(
                        schedule(employee, shift, first),
                        schedule(employee, shift, first.plusDays(1)),
                        schedule(employee, shift, first.plusDays(2)),
                        schedule(employee, shift, first.plusDays(3)),
                        schedule(employee, shift, first.plusDays(4)),
                        schedule(otherEmployee, shift, first)));
        when(userRepository.findAll()).thenReturn(List.of(employee, otherEmployee));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(first), Date.valueOf(last), Set.of(101L)))
                .thenReturn(List.of(
                        Attendance.builder().user(employee).shift(shift).date(Date.valueOf(first))
                                .status(AttendanceStatus.ON_TIME).workedMinutes(480).overtimeMinutes(60)
                                .checkInTime(Timestamp.valueOf(first.atTime(9, 0)))
                                .checkOutTime(Timestamp.valueOf(first.atTime(18, 0))).build(),
                        Attendance.builder().user(employee).shift(shift).date(Date.valueOf(first.plusDays(1)))
                                .status(AttendanceStatus.APPROVED_LEAVE).build(),
                        Attendance.builder().user(employee).shift(shift).date(Date.valueOf(first.plusDays(3)))
                                .status(AttendanceStatus.PENDING_REMOTE).build(),
                        Attendance.builder().user(employee).shift(shift).date(Date.valueOf(first.plusDays(4)))
                                .status(AttendanceStatus.ABSENT).build(),
                        Attendance.builder().user(employee).date(Date.valueOf(first.plusDays(5)))
                                .status(AttendanceStatus.ON_TIME).build()));

        TimesheetDepartmentDraftDTO preview = draftService.preview(period, 11L);

        assertThat(preview.periodId()).isEqualTo(7L);
        assertThat(preview.revisionNumber()).isEqualTo(2);
        assertThat(preview.departmentId()).isEqualTo(11L);
        assertThat(preview.asOfDate()).isEqualTo(last);
        assertThat(preview.finalSnapshot()).isFalse();
        assertThat(preview.scheduledShifts()).isEqualTo(5);
        assertThat(preview.recordedShifts()).isEqualTo(1);
        assertThat(preview.approvedLeaveShifts()).isEqualTo(1);
        assertThat(preview.absentShifts()).isEqualTo(1);
        assertThat(preview.unresolvedShifts()).isEqualTo(2);
        assertThat(preview.unmatchedAttendances()).isEqualTo(1);
        assertThat(preview.scheduledHours()).isEqualByComparingTo(new BigDecimal("40.00"));
        assertThat(preview.recordedHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(preview.overtimeHours()).isEqualByComparingTo(new BigDecimal("1.00"));

        verify(scheduleRepository).findByScheduleDateBetween(Date.valueOf(first), Date.valueOf(last));
        verify(userRepository).findAll();
        verify(attendanceRepository).findByDateBetweenAndUserIdIn(
                Date.valueOf(first), Date.valueOf(last), Set.of(101L));
        verifyNoMoreInteractions(scheduleRepository, userRepository, attendanceRepository);
    }

    @Test
    void previewPopulatesShiftDetailsForMainAndApprovedOvertimeOnSameDay() {
        YearMonth month = YearMonth.of(2020, 10);
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        LocalDate targetDate = LocalDate.of(2020, 10, 11);
        Department dept = Department.builder().id(11L).build();
        User employee = User.builder().id(1316L).fullName("Lê Thu Hương").departmentEntity(dept).build();
        Shift mainShift = Shift.builder().id(7L).shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(17, 0)).breakDurationMinutes(60).build();
        Shift nightShift = Shift.builder().id(8L).shiftName("Ca đêm")
                .startTime(LocalTime.of(21, 0)).endTime(LocalTime.of(6, 0)).breakDurationMinutes(0).build();
        TimesheetPeriod period = TimesheetPeriod.builder().id(7L).month(month.getMonthValue())
                .year(month.getYear()).currentRevision(1).build();

        when(scheduleRepository.findByScheduleDateBetween(Date.valueOf(first), Date.valueOf(last)))
                .thenReturn(List.of(schedule(employee, mainShift, targetDate)));
        when(userRepository.findAll()).thenReturn(List.of(employee));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(
                Date.valueOf(first), Date.valueOf(last), Set.of(1316L)))
                .thenReturn(List.of(
                        Attendance.builder().user(employee).shift(nightShift).date(Date.valueOf(targetDate))
                                .status(AttendanceStatus.ON_TIME)
                                .checkInTime(Timestamp.valueOf(targetDate.atTime(21, 41)))
                                .checkOutTime(Timestamp.valueOf(targetDate.atTime(21, 42)))
                                .workedMinutes(1).overtimeMinutes(1).build()));
        when(employeeRequestRepository.findOverlappingPeriod(
                EnumSet.allOf(EmployeeRequestType.class), Date.valueOf(first), Date.valueOf(last)))
                .thenReturn(List.of(
                        EmployeeRequest.builder()
                                .id(231L)
                                .user(employee)
                                .requestType(EmployeeRequestType.OVERTIME)
                                .status(ApprovalStatus.APPROVED)
                                .startDate(Date.valueOf(targetDate))
                                .endDate(Date.valueOf(targetDate))
                                .payloadJson("{\"otShiftId\":8}")
                                .build()));

        TimesheetDepartmentDraftDTO preview = draftService.preview(period, 11L);

        assertThat(preview.scheduledShifts()).isEqualTo(1);
        assertThat(preview.unresolvedShifts()).isEqualTo(1);
        assertThat(preview.recordedShifts()).isEqualTo(0);
        assertThat(preview.unmatchedAttendances()).isEqualTo(0);
        assertThat(preview.overtimeHours()).isEqualByComparingTo(new BigDecimal("0.02"));

        TimesheetDepartmentDraftDTO.DailyLine line = preview.dailyLines().stream()
                .filter(item -> item.workDate().equals(targetDate))
                .findFirst()
                .orElseThrow();

        assertThat(line.shifts()).hasSize(2);
        TimesheetDepartmentDraftDTO.ShiftDetail mainDetail = line.shifts().get(0);
        assertThat(mainDetail.shiftType()).isEqualTo("MAIN");
        assertThat(mainDetail.shiftName()).isEqualTo("Ca hành chính");
        assertThat(mainDetail.status()).isEqualTo("UNRESOLVED");
        assertThat(mainDetail.scheduledHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        assertThat(mainDetail.recordedHours()).isEqualByComparingTo(new BigDecimal("0.00"));

        TimesheetDepartmentDraftDTO.ShiftDetail otDetail = line.shifts().get(1);
        assertThat(otDetail.shiftType()).isEqualTo("OVERTIME");
        assertThat(otDetail.shiftName()).isEqualTo("Ca đêm");
        assertThat(otDetail.status()).isEqualTo("RECORDED");
        assertThat(otDetail.checkInTime()).isEqualTo("21:41");
        assertThat(otDetail.checkOutTime()).isEqualTo("21:42");
        assertThat(otDetail.overtimeHours()).isEqualByComparingTo(new BigDecimal("0.02"));
        assertThat(otDetail.note()).isEqualTo("Đơn OT đã duyệt");
    }

    private UserShiftSchedule schedule(User user, Shift shift, LocalDate date) {
        return UserShiftSchedule.builder().user(user).shift(shift).scheduleDate(Date.valueOf(date)).build();
    }
}
