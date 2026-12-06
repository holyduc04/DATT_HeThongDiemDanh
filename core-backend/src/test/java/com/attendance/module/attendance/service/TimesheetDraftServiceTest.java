package com.attendance.module.attendance.service;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimesheetDraftServiceTest {
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private UserRepository userRepository;
    @InjectMocks private TimesheetDraftService draftService;

    @Test
    void previewCountsOnlyDepartmentSchedulesAndLeavesSourcesUnchanged() {
        YearMonth month = YearMonth.of(2020, 10);
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        Department visible = Department.builder().id(11L).build();
        Department hidden = Department.builder().id(22L).build();
        User employee = User.builder().id(101L).departmentEntity(visible).build();
        User otherEmployee = User.builder().id(202L).departmentEntity(hidden).build();
        Shift shift = Shift.builder().id(8L).startTime(LocalTime.of(9, 0))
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

    private UserShiftSchedule schedule(User user, Shift shift, LocalDate date) {
        return UserShiftSchedule.builder().user(user).shift(shift).scheduleDate(Date.valueOf(date)).build();
    }
}
