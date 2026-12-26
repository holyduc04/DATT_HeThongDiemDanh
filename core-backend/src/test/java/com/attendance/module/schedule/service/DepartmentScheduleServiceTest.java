package com.attendance.module.schedule.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.DepartmentShiftCapacity;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.DepartmentShiftCapacityRepository;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DepartmentScheduleServiceTest {
    @Mock private DepartmentShiftCapacityRepository capacityRepository;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private UserRepository userRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private DataScopeService dataScopeService;
    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @InjectMocks private DepartmentScheduleService service;

    @Test
    void assignChecksCapacityForEmployeesDepartmentAndShiftOnly() {
        Department department = Department.builder().id(11L).departmentName("Engineering").build();
        User user = User.builder().id(23L).build();
        user.setDepartmentEntity(department);
        Shift shift = Shift.builder().id(5L).shiftName("Sáng").build();
        DepartmentShiftCapacity capacity = new DepartmentShiftCapacity();
        capacity.setDepartment(department);
        capacity.setShift(shift);
        capacity.setMaxSlots(1);

        when(dataScopeService.canAccessUser(23L, "schedule:assign")).thenReturn(true);
        when(userRepository.findById(23L)).thenReturn(Optional.of(user));
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
        when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
        when(capacityRepository.lockByDepartmentAndShift(11L, 5L)).thenReturn(Optional.of(capacity));
        when(scheduleRepository.countDepartmentAssignedSlots(eq(11L), eq(5L), any(Date.class), anyList())).thenReturn(1L);

        assertThatThrownBy(() -> service.assign(23L, 5L, Date.valueOf("2026-11-03"), null, User.builder().id(99L).build()))
                .isInstanceOf(AppException.class);
        verify(scheduleRepository).countDepartmentAssignedSlots(eq(11L), eq(5L), any(Date.class), anyList());
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignWithinDepartmentCapacitySavesSchedule() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift shift = shift(5L);
        Date date = Date.valueOf("2026-11-03");
        User operator = User.builder().id(99L).build();

        givenAccessibleUser(user);
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
        when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
        when(capacityRepository.lockByDepartmentAndShift(11L, 5L)).thenReturn(Optional.of(capacity(department, shift, 2)));
        when(scheduleRepository.countDepartmentAssignedSlots(11L, 5L, date, List.of(23L))).thenReturn(1L);
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserShiftSchedule saved = service.assign(23L, 5L, date, "planned", operator);

        assertThat(saved.getUser()).isSameAs(user);
        assertThat(saved.getShift()).isSameAs(shift);
        assertThat(saved.getDepartment()).isSameAs(department);
        verify(scheduleRepository).saveAndFlush(any(UserShiftSchedule.class));
    }

    @Test
    void assignWithZeroCapacityTreatsCapacityAsUnlimited() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift shift = shift(5L);
        Date date = Date.valueOf("2026-11-03");
        givenAccessibleUser(user);
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
        when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
        when(capacityRepository.lockByDepartmentAndShift(11L, 5L)).thenReturn(Optional.of(capacity(department, shift, 0)));
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.assign(23L, 5L, date, null, User.builder().id(99L).build());

        verify(scheduleRepository, never()).countDepartmentAssignedSlots(anyLong(), anyLong(), any(Date.class), anyList());
        verify(scheduleRepository).saveAndFlush(any(UserShiftSchedule.class));
    }

    @Test
    void assignWithoutConfiguredCapacityStillSavesSchedule() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift shift = shift(5L);
        Date date = Date.valueOf("2026-11-03");
        givenAccessibleUser(user);
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
        when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
        when(capacityRepository.lockByDepartmentAndShift(11L, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.assign(23L, 5L, date, null, User.builder().id(99L).build());

        verify(scheduleRepository, never()).countDepartmentAssignedSlots(anyLong(), anyLong(), any(Date.class), anyList());
        verify(scheduleRepository).saveAndFlush(any(UserShiftSchedule.class));
    }

    @Test
    void assignCountsOnlyTargetDepartmentAndShift() {
        Department target = department(22L);
        User user = user(23L, target);
        Shift shift = shift(5L);
        Date date = Date.valueOf("2026-11-03");
        givenAccessibleUser(user);
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
        when(departmentRepository.lockById(22L)).thenReturn(Optional.of(target));
        when(capacityRepository.lockByDepartmentAndShift(22L, 5L)).thenReturn(Optional.of(capacity(target, shift, 1)));
        when(scheduleRepository.countDepartmentAssignedSlots(22L, 5L, date, List.of(23L))).thenReturn(0L);
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.assign(23L, 5L, date, null, User.builder().id(99L).build());

        verify(capacityRepository).lockByDepartmentAndShift(22L, 5L);
        verify(scheduleRepository).countDepartmentAssignedSlots(22L, 5L, date, List.of(23L));
        verify(capacityRepository, never()).lockByDepartmentAndShift(11L, 5L);
    }

    @Test
    void assignRejectsDuplicateActiveSameShiftOnSameDay() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift shift = timedShift(5L, "Ca hành chính", LocalTime.of(8, 0), LocalTime.of(17, 0));
        Date date = Date.valueOf("2026-12-27");
        UserShiftSchedule existing = UserShiftSchedule.builder().id(4638L).user(user).shift(shift).scheduleDate(date).build();
        givenAccessibleUser(user);
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-26"), Date.valueOf("2026-12-28")))
                .thenReturn(List.of(existing));

        assertThatThrownBy(() -> service.assign(23L, 5L, date, "phân lại", User.builder().id(99L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Nhân viên đã được phân ca Ca hành chính trong ngày 27/12/2026");
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignAllowsReassigningSameShiftWhenOldRowSuppressedByLifoDayOff() {
        EffectiveDayRuleService ruleService = mock(EffectiveDayRuleService.class);
        ReflectionTestUtils.setField(service, "effectiveDayRuleService", ruleService);
        try {
            Department department = department(11L);
            User user = user(23L, department);
            Shift shift = timedShift(5L, "Ca hành chính", LocalTime.of(8, 0), LocalTime.of(17, 0));
            Date date = Date.valueOf("2026-12-26");
            UserShiftSchedule suppressedOld = UserShiftSchedule.builder()
                    .id(4385L).user(user).shift(shift).scheduleDate(date).updatedAt(null).build();

            givenAccessibleUser(user);
            when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
            when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-25"), Date.valueOf("2026-12-27")))
                    .thenReturn(List.of(suppressedOld));
            when(ruleService.resolveForSchedule(user, LocalDate.of(2026, 12, 26), suppressedOld))
                    .thenReturn(new EffectiveDayRuleService.EffectiveDayRule(
                            11L, "Hủy thứ 7", false, false, null, null, 480, 0, 480,
                            new BigDecimal("1.00"), false, "REST_DAY", false, false, false));
            when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
            when(capacityRepository.lockByDepartmentAndShift(11L, 5L)).thenReturn(Optional.of(capacity(department, shift, 1)));
            when(scheduleRepository.countDepartmentAssignedSlots(11L, 5L, date, List.of(23L))).thenReturn(0L);
            when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 5L)).thenReturn(Optional.of(suppressedOld));
            when(scheduleRepository.saveAndFlush(suppressedOld)).thenReturn(suppressedOld);

            UserShiftSchedule saved = service.assign(23L, 5L, date, "trực bổ sung", User.builder().id(99L).build());

            assertThat(saved).isSameAs(suppressedOld);
            assertThat(saved.getNote()).isEqualTo("trực bổ sung");
            assertThat(saved.getUpdatedAt()).isNotNull();
            verify(scheduleRepository).saveAndFlush(suppressedOld);
        } finally {
            ReflectionTestUtils.setField(service, "effectiveDayRuleService", null);
        }
    }

    @Test
    void assignRejectsDateBeforeEmploymentStartDate() {
        Department department = department(11L);
        User user = user(23L, department);
        Date date = Date.valueOf("2026-11-03");
        givenAccessibleUser(user);
        when(employmentProfileRepository.findByUserId(23L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(23L).startDate(LocalDate.of(2026, 11, 10)).build()));

        assertThatThrownBy(() -> service.assign(23L, 5L, date, null, User.builder().id(99L).build()))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        verifyNoInteractions(shiftRepository, departmentRepository, capacityRepository);
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignRejectsDateAfterEmploymentEndDate() {
        Department department = department(11L);
        User user = user(23L, department);
        Date date = Date.valueOf("2026-11-25");
        givenAccessibleUser(user);
        when(employmentProfileRepository.findByUserId(23L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(23L)
                        .startDate(LocalDate.of(2026, 10, 1))
                        .endDate(LocalDate.of(2026, 11, 20))
                        .build()));

        assertThatThrownBy(() -> service.assign(23L, 5L, date, null, User.builder().id(99L).build()))
                .isInstanceOf(AppException.class)
                .satisfies(ex -> assertThat(((AppException) ex).getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        verifyNoInteractions(shiftRepository, departmentRepository, capacityRepository);
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignAllowsDateOnStartDateWhenEndDateIsNull() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift shift = shift(5L);
        Date date = Date.valueOf("2026-11-10");
        givenAccessibleUser(user);
        when(employmentProfileRepository.findByUserId(23L)).thenReturn(Optional.of(
                EmploymentProfile.builder().userId(23L).startDate(LocalDate.of(2026, 11, 10)).build()));
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(shift));
        when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
        when(capacityRepository.lockByDepartmentAndShift(11L, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserShiftSchedule saved = service.assign(23L, 5L, date, null, User.builder().id(99L).build());

        assertThat(saved.getScheduleDate()).isEqualTo(date);
        verify(scheduleRepository).saveAndFlush(any(UserShiftSchedule.class));
    }

    @Test
    void assignableUsersIncludesDepartmentAndEmploymentStatus() {
        Department hrDept = Department.builder().id(16L).departmentName("Phòng Nhân sự").build();
        User activeUser = User.builder().id(1L).fullName("Đặng Hồng Nhung").role("ROLE_MANAGER").departmentEntity(hrDept).build();
        User probationUser = User.builder().id(2L).fullName("Nguyễn Văn Thử").role("ROLE_EMPLOYEE").departmentEntity(hrDept).build();
        User internUser = User.builder().id(3L).fullName("Lê Thực Tập").role("ROLE_INTERN").departmentEntity(hrDept).build();

        when(dataScopeService.visibleUserIds("schedule:assign")).thenReturn(java.util.Set.of(1L, 2L, 3L));
        when(userRepository.findByIdIn(any())).thenReturn(List.of(activeUser, probationUser, internUser));
        when(employmentProfileRepository.findByUserIdIn(any())).thenReturn(List.of(
                EmploymentProfile.builder().userId(1L).employmentStatus(EmploymentStatus.ACTIVE).build(),
                EmploymentProfile.builder().userId(2L).employmentStatus(EmploymentStatus.PROBATION).build()
        ));

        List<DepartmentScheduleService.AssignableUser> result = service.assignableUsers();

        assertThat(result).hasSize(3);
        assertThat(result).anySatisfy(u -> {
            assertThat(u.id()).isEqualTo(1L);
            assertThat(u.departmentName()).isEqualTo("Phòng Nhân sự");
            assertThat(u.department()).isEqualTo("Phòng Nhân sự");
            assertThat(u.employmentStatus()).isEqualTo("ACTIVE");
        });
        assertThat(result).anySatisfy(u -> {
            assertThat(u.id()).isEqualTo(2L);
            assertThat(u.employmentStatus()).isEqualTo("PROBATION");
        });
        assertThat(result).anySatisfy(u -> {
            assertThat(u.id()).isEqualTo(3L);
            assertThat(u.employmentStatus()).isEqualTo("INTERN");
        });
    }

    @Test
    void assignRejectsOverlappingShiftOnSameDay() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift dayShift = timedShift(5L, "Ca hành chính", LocalTime.of(8, 0), LocalTime.of(17, 0));
        Shift afternoonShift = timedShift(6L, "Ca chiều", LocalTime.of(13, 0), LocalTime.of(21, 0));
        Date date = Date.valueOf("2026-12-28");

        givenAccessibleUser(user);
        when(shiftRepository.findById(6L)).thenReturn(Optional.of(afternoonShift));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-27"), Date.valueOf("2026-12-29")))
                .thenReturn(List.of(UserShiftSchedule.builder().id(1L).user(user).shift(dayShift).scheduleDate(date).build()));

        assertThatThrownBy(() -> service.assign(23L, 6L, date, null, User.builder().id(99L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("bị trùng với ca Ca hành chính");
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignAllowsAdjacentNonOverlappingShiftsOnSameDay() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift dayShift = timedShift(5L, "Ca hành chính", LocalTime.of(8, 0), LocalTime.of(17, 0));
        Shift eveningShift = timedShift(7L, "Ca tối", LocalTime.of(17, 0), LocalTime.of(22, 0));
        Date date = Date.valueOf("2026-12-28");

        givenAccessibleUser(user);
        when(shiftRepository.findById(7L)).thenReturn(Optional.of(eveningShift));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-27"), Date.valueOf("2026-12-29")))
                .thenReturn(List.of(UserShiftSchedule.builder().id(1L).user(user).shift(dayShift).scheduleDate(date).build()));
        when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
        when(capacityRepository.lockByDepartmentAndShift(11L, 7L)).thenReturn(Optional.empty());
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 7L)).thenReturn(Optional.empty());
        when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        UserShiftSchedule saved = service.assign(23L, 7L, date, "tối", User.builder().id(99L).build());
        assertThat(saved.getShift()).isSameAs(eveningShift);
        assertThat(saved.getUpdatedAt()).isNotNull();
    }

    @Test
    void assignRejectsMorningShiftOverlappingPreviousNightOvernightShift() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift nightShift = timedShift(12L, "Ca OT đêm", LocalTime.of(20, 0), LocalTime.of(6, 0));
        Shift earlyShift = timedShift(8L, "Ca sớm", LocalTime.of(5, 0), LocalTime.of(13, 0));
        Date prevDate = Date.valueOf("2026-12-26");
        Date targetDate = Date.valueOf("2026-12-27");

        givenAccessibleUser(user);
        when(shiftRepository.findById(8L)).thenReturn(Optional.of(earlyShift));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-26"), Date.valueOf("2026-12-28")))
                .thenReturn(List.of(UserShiftSchedule.builder().id(2L).user(user).shift(nightShift).scheduleDate(prevDate).build()));

        assertThatThrownBy(() -> service.assign(23L, 8L, targetDate, null, User.builder().id(99L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("bị trùng với ca Ca OT đêm");
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignAllowsNormalMorningShiftAfterPreviousNightShiftEnds() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift nightShift = timedShift(12L, "Ca OT đêm", LocalTime.of(20, 0), LocalTime.of(6, 0));
        Shift officeShift = timedShift(5L, "Ca hành chính", LocalTime.of(8, 0), LocalTime.of(17, 0));
        Date prevDate = Date.valueOf("2026-12-26");
        Date targetDate = Date.valueOf("2026-12-27");

        givenAccessibleUser(user);
        when(shiftRepository.findById(5L)).thenReturn(Optional.of(officeShift));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-26"), Date.valueOf("2026-12-28")))
                .thenReturn(List.of(UserShiftSchedule.builder().id(2L).user(user).shift(nightShift).scheduleDate(prevDate).build()));
        when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
        when(capacityRepository.lockByDepartmentAndShift(11L, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, targetDate, 5L)).thenReturn(Optional.empty());
        when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        UserShiftSchedule saved = service.assign(23L, 5L, targetDate, null, User.builder().id(99L).build());
        assertThat(saved.getShift()).isSameAs(officeShift);
    }

    @Test
    void assignRejectsOvernightShiftOverlappingNextMorningShift() {
        Department department = department(11L);
        User user = user(23L, department);
        Shift nightShift = timedShift(12L, "Ca OT đêm", LocalTime.of(20, 0), LocalTime.of(6, 0));
        Shift earlyNextDay = timedShift(8L, "Ca sáng sớm", LocalTime.of(5, 0), LocalTime.of(13, 0));
        Date targetDate = Date.valueOf("2026-12-26");
        Date nextDate = Date.valueOf("2026-12-27");

        givenAccessibleUser(user);
        when(shiftRepository.findById(12L)).thenReturn(Optional.of(nightShift));
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-25"), Date.valueOf("2026-12-27")))
                .thenReturn(List.of(UserShiftSchedule.builder().id(3L).user(user).shift(earlyNextDay).scheduleDate(nextDate).build()));

        assertThatThrownBy(() -> service.assign(23L, 12L, targetDate, null, User.builder().id(99L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("bị trùng với ca Ca sáng sớm");
        verify(scheduleRepository, never()).saveAndFlush(any());
    }

    @Test
    void assignRejectsOverlapWithApprovedOvertimeRequest() {
        EmployeeRequestRepository reqRepo = mock(EmployeeRequestRepository.class);
        ReflectionTestUtils.setField(service, "employeeRequestRepository", reqRepo);
        try {
            Department department = department(11L);
            User user = user(23L, department);
            Shift nightShift = timedShift(12L, "Ca đêm", LocalTime.of(21, 0), LocalTime.of(5, 0));
            Date date = Date.valueOf("2026-12-26");

            givenAccessibleUser(user);
            when(shiftRepository.findById(12L)).thenReturn(Optional.of(nightShift));
            when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-25"), Date.valueOf("2026-12-27")))
                    .thenReturn(List.of());
            when(reqRepo.findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                    EmployeeRequestType.OVERTIME, 23L, List.of(ApprovalStatus.APPROVED),
                    Date.valueOf("2026-12-27"), Date.valueOf("2026-12-25")))
                    .thenReturn(List.of(EmployeeRequest.builder()
                            .id(117L).user(user).requestType(EmployeeRequestType.OVERTIME).status(ApprovalStatus.APPROVED)
                            .startDate(date).endDate(date)
                            .payloadJson("{\"otShiftId\":12,\"otStartAt\":\"2026-12-26 20:00:00\",\"otEndAt\":\"2026-12-27 06:00:00\"}")
                            .build()));

            assertThatThrownBy(() -> service.assign(23L, 12L, date, null, User.builder().id(99L).build()))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("đơn tăng ca (OT) đã duyệt");
            verify(scheduleRepository, never()).saveAndFlush(any());
        } finally {
            ReflectionTestUtils.setField(service, "employeeRequestRepository", null);
        }
    }

    @Test
    void assignIgnoresSuppressedOldShiftOnCanceledDayOffUnderLifo() {
        EffectiveDayRuleService ruleService = mock(EffectiveDayRuleService.class);
        ReflectionTestUtils.setField(service, "effectiveDayRuleService", ruleService);
        try {
            Department department = department(11L);
            User user = user(23L, department);
            Shift oldCanceledOffice = timedShift(5L, "Ca hành chính", LocalTime.of(8, 0), LocalTime.of(17, 0));
            Shift newManualShift = timedShift(6L, "Ca trực bù", LocalTime.of(9, 0), LocalTime.of(15, 0));
            Date date = Date.valueOf("2026-12-26");
            UserShiftSchedule suppressedOld = UserShiftSchedule.builder()
                    .id(4385L).user(user).shift(oldCanceledOffice).scheduleDate(date).updatedAt(null).build();

            givenAccessibleUser(user);
            when(shiftRepository.findById(6L)).thenReturn(Optional.of(newManualShift));
            when(scheduleRepository.findByUserIdAndScheduleDateBetween(23L, Date.valueOf("2026-12-25"), Date.valueOf("2026-12-27")))
                    .thenReturn(List.of(suppressedOld));
            when(ruleService.resolveForSchedule(user, LocalDate.of(2026, 12, 26), suppressedOld))
                    .thenReturn(new EffectiveDayRuleService.EffectiveDayRule(
                            11L, "Hủy thứ 7", false, false, null, null, 480, 0, 480,
                            new BigDecimal("1.00"), false, "REST_DAY", false, false, false));
            when(departmentRepository.lockById(11L)).thenReturn(Optional.of(department));
            when(capacityRepository.lockByDepartmentAndShift(11L, 6L)).thenReturn(Optional.empty());
            when(scheduleRepository.findByUserIdAndScheduleDateAndShiftId(23L, date, 6L)).thenReturn(Optional.empty());
            when(scheduleRepository.saveAndFlush(any(UserShiftSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

            UserShiftSchedule saved = service.assign(23L, 6L, date, "trực bù", User.builder().id(99L).build());
            assertThat(saved.getShift()).isSameAs(newManualShift);
            assertThat(saved.getUpdatedAt()).isNotNull();
        } finally {
            ReflectionTestUtils.setField(service, "effectiveDayRuleService", null);
        }
    }

    private static Shift timedShift(Long id, String name, LocalTime start, LocalTime end) {
        return Shift.builder().id(id).shiftName(name).startTime(start).endTime(end).build();
    }

    private void givenAccessibleUser(User user) {
        when(dataScopeService.canAccessUser(user.getId(), "schedule:assign")).thenReturn(true);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    private static Department department(Long id) {
        return Department.builder().id(id).departmentName("Department " + id).build();
    }

    private static User user(Long id, Department department) {
        User user = User.builder().id(id).build();
        user.setDepartmentEntity(department);
        return user;
    }

    private static Shift shift(Long id) {
        return Shift.builder().id(id).shiftName("Morning").build();
    }

    private static DepartmentShiftCapacity capacity(Department department, Shift shift, int maxSlots) {
        DepartmentShiftCapacity capacity = new DepartmentShiftCapacity();
        capacity.setDepartment(department);
        capacity.setShift(shift);
        capacity.setMaxSlots(maxSlots);
        return capacity;
    }
}
