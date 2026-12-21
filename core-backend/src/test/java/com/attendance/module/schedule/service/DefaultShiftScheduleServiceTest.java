package com.attendance.module.schedule.service;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DefaultShiftScheduleServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private UserShiftScheduleRepository userShiftScheduleRepository;
    @Mock private WorkingDayService workingDayService;
    @Mock private EmploymentProfileRepository employmentProfileRepository;

    private DefaultShiftScheduleService service;
    private Shift defaultShift;

    @BeforeEach
    void setUp() {
        service = new DefaultShiftScheduleService(
                userRepository, shiftRepository, userShiftScheduleRepository,
                workingDayService, employmentProfileRepository);
        defaultShift = Shift.builder()
                .id(5L)
                .shiftCode("CA_HANH_CHINH")
                .shiftName("Ca hành chính")
                .status(AccountStatus.ACTIVE)
                .build();
    }

    @Test
    void assignDefaultShiftsForUser_AssignsWorkingNonHolidayDaysAndSkipsExisting() {
        User user = User.builder()
                .id(10L)
                .status(AccountStatus.ACTIVE)
                .departmentEntity(Department.builder().id(2L).departmentName("Kỹ thuật").build())
                .build();
        LocalDate mon = LocalDate.of(2026, 12, 7);
        LocalDate tue = LocalDate.of(2026, 12, 8);
        LocalDate wedHoliday = LocalDate.of(2026, 12, 9);
        LocalDate satOff = LocalDate.of(2026, 12, 12);

        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(shiftRepository.findByShiftCode("CA_HANH_CHINH")).thenReturn(Optional.of(defaultShift));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(10L, Date.valueOf(mon), Date.valueOf(satOff)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(99L).scheduleDate(Date.valueOf(mon)).build()));

        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(0);
            return d.getDayOfWeek().getValue() <= 5;
        });
        when(workingDayService.findActiveHoliday(any(LocalDate.class))).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(0);
            return d.equals(wedHoliday) ? Optional.of(new CalendarException()) : Optional.empty();
        });
        when(userShiftScheduleRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        int created = service.assignDefaultShiftsForUser(10L, null, mon, satOff);

        // Tue, Thu, Fri = 3 days (Mon already exists, Wed is holiday, Sat is weekend)
        assertEquals(3, created);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserShiftSchedule>> captor = ArgumentCaptor.forClass(List.class);
        verify(userShiftScheduleRepository).saveAll(captor.capture());
        List<LocalDate> dates = captor.getValue().stream()
                .map(s -> s.getScheduleDate().toLocalDate())
                .toList();
        assertEquals(List.of(tue, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11)), dates);
    }

    @Test
    void ensureDefaultShiftsForActiveUsers_SkipsInactiveAndAlreadyScheduledUsers() {
        User unscheduled = User.builder().id(1L).status(AccountStatus.ACTIVE).build();
        User rostered = User.builder().id(2L).status(AccountStatus.ACTIVE).build();
        User inactive = User.builder().id(3L).status(AccountStatus.INACTIVE).build();

        LocalDate from = LocalDate.of(2026, 12, 7);
        LocalDate to = LocalDate.of(2026, 12, 8);

        when(shiftRepository.findByShiftCode("CA_HANH_CHINH")).thenReturn(Optional.of(defaultShift));
        when(userRepository.findAll()).thenReturn(List.of(unscheduled, rostered, inactive));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(2L, Date.valueOf(from), Date.valueOf(to)))
                .thenReturn(List.of(UserShiftSchedule.builder().id(50L).scheduleDate(Date.valueOf(from)).build()));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(1L, Date.valueOf(from), Date.valueOf(to)))
                .thenReturn(List.of());
        when(userRepository.findById(1L)).thenReturn(Optional.of(unscheduled));
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
        when(workingDayService.findActiveHoliday(any(LocalDate.class))).thenReturn(Optional.empty());
        when(userShiftScheduleRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        int total = service.ensureDefaultShiftsForActiveUsers(from, to);

        assertEquals(2, total);
        verify(userRepository, never()).findById(2L);
        verify(userRepository, never()).findById(3L);
    }

    @Test
    void assignDefaultShiftsForUser_ClampsToEmploymentStartAndEndDate() {
        User user = User.builder().id(11L).status(AccountStatus.ACTIVE).build();
        LocalDate from = LocalDate.of(2026, 12, 7);   // Mon
        LocalDate start = LocalDate.of(2026, 12, 9);  // Wed
        LocalDate end = LocalDate.of(2026, 12, 10);   // Thu
        LocalDate to = LocalDate.of(2026, 12, 11);    // Fri

        when(userRepository.findById(11L)).thenReturn(Optional.of(user));
        when(employmentProfileRepository.findByUserId(11L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(11L).startDate(start).endDate(end).build()));
        when(shiftRepository.findByShiftCode("CA_HANH_CHINH")).thenReturn(Optional.of(defaultShift));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(11L, Date.valueOf(start), Date.valueOf(end)))
                .thenReturn(List.of());
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
        when(workingDayService.findActiveHoliday(any(LocalDate.class))).thenReturn(Optional.empty());
        when(userShiftScheduleRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        int created = service.assignDefaultShiftsForUser(11L, null, from, to);

        assertEquals(2, created);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserShiftSchedule>> captor = ArgumentCaptor.forClass(List.class);
        verify(userShiftScheduleRepository).saveAll(captor.capture());
        List<LocalDate> dates = captor.getValue().stream()
                .map(s -> s.getScheduleDate().toLocalDate())
                .toList();
        assertEquals(List.of(start, end), dates);
    }

    @Test
    void assignDefaultShiftsForUser_ReturnsZeroWhenWindowOutsideEmploymentPeriod() {
        User user = User.builder().id(12L).status(AccountStatus.ACTIVE).build();
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 10);

        when(userRepository.findById(12L)).thenReturn(Optional.of(user));
        when(employmentProfileRepository.findByUserId(12L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(12L).startDate(LocalDate.of(2026, 12, 15)).build()));

        int beforeStart = service.assignDefaultShiftsForUser(12L, null, from, to);

        assertEquals(0, beforeStart);
        verifyNoInteractions(userShiftScheduleRepository);

        when(employmentProfileRepository.findByUserId(12L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(12L)
                        .startDate(LocalDate.of(2026, 10, 1))
                        .endDate(LocalDate.of(2026, 11, 30))
                        .build()));

        int afterEnd = service.assignDefaultShiftsForUser(12L, null, from, to);

        assertEquals(0, afterEnd);
        verifyNoInteractions(userShiftScheduleRepository);
    }

    @Test
    void assignDefaultShiftsForNewUserAsync_UsesProfileStartDateAndExtendsHorizon() {
        LocalDate today = LocalDate.now();
        LocalDate futureStart = today.plusMonths(2).withDayOfMonth(10);
        LocalDate expectedFutureEnd = YearMonth.from(futureStart).plusMonths(1).atEndOfMonth();
        User futureUser = User.builder().id(13L).status(AccountStatus.ACTIVE).build();

        when(employmentProfileRepository.findByUserId(13L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(13L).startDate(futureStart).build()));
        when(userRepository.findById(13L)).thenReturn(Optional.of(futureUser));
        when(shiftRepository.findByShiftCode("CA_HANH_CHINH")).thenReturn(Optional.of(defaultShift));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                13L, Date.valueOf(futureStart), Date.valueOf(expectedFutureEnd)))
                .thenReturn(List.of());
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
        when(workingDayService.findActiveHoliday(any(LocalDate.class))).thenReturn(Optional.empty());
        when(userShiftScheduleRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        service.assignDefaultShiftsForNewUserAsync(13L, null);

        verify(userShiftScheduleRepository).findByUserIdAndScheduleDateBetween(
                13L, Date.valueOf(futureStart), Date.valueOf(expectedFutureEnd));

        LocalDate pastStart = today.minusDays(5);
        LocalDate expectedDefaultEnd = YearMonth.from(today).plusMonths(1).atEndOfMonth();
        User backdatedUser = User.builder().id(14L).status(AccountStatus.ACTIVE).build();

        when(employmentProfileRepository.findByUserId(14L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(14L).startDate(pastStart).build()));
        when(userRepository.findById(14L)).thenReturn(Optional.of(backdatedUser));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                14L, Date.valueOf(pastStart), Date.valueOf(expectedDefaultEnd)))
                .thenReturn(List.of());

        service.assignDefaultShiftsForNewUserAsync(14L, null);

        verify(userShiftScheduleRepository).findByUserIdAndScheduleDateBetween(
                14L, Date.valueOf(pastStart), Date.valueOf(expectedDefaultEnd));
    }

    @Test
    void ensureDefaultShiftsForActiveUsers_ClampsEachUserToEmploymentPeriod() {
        User midMonthHire = User.builder().id(21L).status(AccountStatus.ACTIVE).build();
        User futureHire = User.builder().id(22L).status(AccountStatus.ACTIVE).build();
        User endedEmployee = User.builder().id(23L).status(AccountStatus.ACTIVE).build();

        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 10);
        LocalDate hireStart = LocalDate.of(2026, 12, 8);

        when(shiftRepository.findByShiftCode("CA_HANH_CHINH")).thenReturn(Optional.of(defaultShift));
        when(userRepository.findAll()).thenReturn(List.of(midMonthHire, futureHire, endedEmployee));
        when(employmentProfileRepository.findByUserId(21L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(21L).startDate(hireStart).build()));
        when(employmentProfileRepository.findByUserId(22L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(22L).startDate(LocalDate.of(2026, 12, 20)).build()));
        when(employmentProfileRepository.findByUserId(23L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(23L)
                        .startDate(LocalDate.of(2026, 10, 1))
                        .endDate(LocalDate.of(2026, 11, 30))
                        .build()));
        when(userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(21L, Date.valueOf(hireStart), Date.valueOf(to)))
                .thenReturn(List.of());
        when(userRepository.findById(21L)).thenReturn(Optional.of(midMonthHire));
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
        when(workingDayService.findActiveHoliday(any(LocalDate.class))).thenReturn(Optional.empty());
        when(userShiftScheduleRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        int total = service.ensureDefaultShiftsForActiveUsers(from, to);

        assertEquals(3, total);
        verify(userShiftScheduleRepository, atLeastOnce()).findByUserIdAndScheduleDateBetween(21L, Date.valueOf(hireStart), Date.valueOf(to));
        verify(userRepository, never()).findById(22L);
        verify(userRepository, never()).findById(23L);
    }
}
