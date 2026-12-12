package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.UserRole;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.leave.repository.AnnualLeavePeriodRepository;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnnualLeaveAutoInitializationTest {

    @Mock private AnnualLeavePeriodRepository periodRepository;
    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private LeaveRequestDayRepository dayRepository;
    @Mock private UserRepository userRepository;
    @Mock private WorkingDayService workingDayService;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private CalendarExceptionRepository holidayRepository;

    private AnnualLeaveService annualLeaveService;

    @BeforeEach
    void setUp() {
        annualLeaveService = new AnnualLeaveService(
                periodRepository,
                employmentProfileRepository,
                dayRepository,
                userRepository,
                workingDayService,
                scheduleRepository,
                holidayRepository
        );
    }

    @Test
    void calculateFirstYearQualifyingMonthsFollowsDay15Cutoff() {
        int currentYear = LocalDate.now().getYear();
        assertThat(annualLeaveService.calculateFirstYearQualifyingMonths(LocalDate.of(currentYear, 10, 1), currentYear)).isEqualTo(3);
        assertThat(annualLeaveService.calculateFirstYearQualifyingMonths(LocalDate.of(currentYear, 11, 23), currentYear)).isEqualTo(1);
        assertThat(annualLeaveService.calculateFirstYearQualifyingMonths(LocalDate.of(currentYear - 1, 5, 20), currentYear)).isEqualTo(12);
        assertThat(annualLeaveService.calculateFirstYearQualifyingMonths(LocalDate.of(currentYear + 1, 1, 1), currentYear)).isEqualTo(0);
    }

    @Test
    void initializeOnOnboardingUsesReferenceWhenNoOverrideAndHonorsCustomDays() {
        int currentYear = LocalDate.now().getYear();
        LocalDate start = LocalDate.of(currentYear, 10, 1);

        User staff = User.builder().id(200L).fullName("Nhân viên A").role(UserRole.STAFF.value()).status(AccountStatus.ACTIVE).build();
        EmploymentProfile staffProfile = EmploymentProfile.builder()
                .userId(200L)
                .employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(start)
                .build();
        when(userRepository.findById(200L)).thenReturn(Optional.of(staff));
        when(employmentProfileRepository.findByUserId(200L)).thenReturn(Optional.of(staffProfile));
        when(periodRepository.findByUserIdAndLeaveYear(200L, currentYear)).thenReturn(Optional.empty());

        boolean createdDefault = annualLeaveService.initializeOnOnboarding(200L, start, "NORMAL", null, 1304L);
        assertThat(createdDefault).isTrue();
        ArgumentCaptor<AnnualLeavePeriod> periodCaptor = ArgumentCaptor.forClass(AnnualLeavePeriod.class);
        verify(periodRepository).save(periodCaptor.capture());
        assertThat(periodCaptor.getValue().getGrantedDays()).isEqualTo(3);
        assertThat(periodCaptor.getValue().getStatutoryRoundedDays()).isEqualTo(3);
        assertThat(periodCaptor.getValue().getEntitlementBasis()).startsWith("Tự động khởi tạo");

        User customUser = User.builder().id(201L).fullName("Nhân viên B").role(UserRole.STAFF.value()).status(AccountStatus.ACTIVE).build();
        EmploymentProfile customProfile = EmploymentProfile.builder()
                .userId(201L)
                .employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(start)
                .build();
        when(userRepository.findById(201L)).thenReturn(Optional.of(customUser));
        when(employmentProfileRepository.findByUserId(201L)).thenReturn(Optional.of(customProfile));
        when(periodRepository.findByUserIdAndLeaveYear(201L, currentYear)).thenReturn(Optional.empty());

        boolean createdOverride = annualLeaveService.initializeOnOnboarding(201L, start, "NORMAL", 7, 1304L);
        assertThat(createdOverride).isTrue();
        ArgumentCaptor<AnnualLeavePeriod> overrideCaptor = ArgumentCaptor.forClass(AnnualLeavePeriod.class);
        verify(periodRepository, org.mockito.Mockito.times(2)).save(overrideCaptor.capture());
        AnnualLeavePeriod savedOverride = overrideCaptor.getAllValues().get(1);
        assertThat(savedOverride.getGrantedDays()).isEqualTo(7);
        assertThat(savedOverride.getStatutoryRoundedDays()).isEqualTo(3);
        assertThat(savedOverride.getEntitlementBasis()).contains("HR nhập 7 ngày");
    }

    @Test
    void initializeOnOnboardingSkipsInternWithoutOverrideButAllowsExplicitGrant() {
        int currentYear = LocalDate.now().getYear();
        LocalDate start = LocalDate.of(currentYear, 11, 23);

        User intern = User.builder().id(300L).fullName("Thực tập sinh").role(UserRole.INTERN.value()).status(AccountStatus.ACTIVE).build();
        EmploymentProfile internProfile = EmploymentProfile.builder()
                .userId(300L)
                .employmentStatus(EmploymentStatus.INTERN)
                .startDate(start)
                .build();
        when(userRepository.findById(300L)).thenReturn(Optional.of(intern));
        when(employmentProfileRepository.findByUserId(300L)).thenReturn(Optional.of(internProfile));

        assertThat(annualLeaveService.initializeOnOnboarding(300L, start, "NORMAL", null, 1304L)).isFalse();
        verify(periodRepository, never()).save(any());

        when(periodRepository.findByUserIdAndLeaveYear(300L, currentYear)).thenReturn(Optional.empty());
        assertThat(annualLeaveService.initializeOnOnboarding(300L, start, "NORMAL", 2, 1304L)).isTrue();
        ArgumentCaptor<AnnualLeavePeriod> captor = ArgumentCaptor.forClass(AnnualLeavePeriod.class);
        verify(periodRepository).save(captor.capture());
        assertThat(captor.getValue().getGrantedDays()).isEqualTo(2);
    }

    @Test
    void initializeMissingForYearCreatesForActiveStaffAndSkipsInternsAndExisting() {
        int currentYear = LocalDate.now().getYear();
        User staffMissing = User.builder().id(401L).role(UserRole.STAFF.value()).status(AccountStatus.ACTIVE).build();
        User staffExisting = User.builder().id(402L).role(UserRole.STAFF.value()).status(AccountStatus.ACTIVE).build();
        User intern = User.builder().id(403L).role(UserRole.INTERN.value()).status(AccountStatus.ACTIVE).build();

        EmploymentProfile pMissing = EmploymentProfile.builder().userId(401L).employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(LocalDate.of(currentYear, 10, 1)).build();
        EmploymentProfile pExisting = EmploymentProfile.builder().userId(402L).employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(LocalDate.of(currentYear, 10, 1)).build();

        when(userRepository.findAll()).thenReturn(List.of(staffMissing, staffExisting, intern));
        when(employmentProfileRepository.findByUserId(401L)).thenReturn(Optional.of(pMissing));
        when(employmentProfileRepository.findByUserId(402L)).thenReturn(Optional.of(pExisting));
        when(periodRepository.findByUserIdAndLeaveYear(401L, currentYear)).thenReturn(Optional.empty());
        when(periodRepository.findByUserIdAndLeaveYear(402L, currentYear)).thenReturn(Optional.of(new AnnualLeavePeriod()));

        int initialized = annualLeaveService.initializeMissingForYear(currentYear, null, null);
        assertThat(initialized).isEqualTo(1);
        ArgumentCaptor<AnnualLeavePeriod> captor = ArgumentCaptor.forClass(AnnualLeavePeriod.class);
        verify(periodRepository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(401L);
        assertThat(captor.getValue().getGrantedDays()).isEqualTo(3);
    }

    @Test
    void upsertEmployeeAnnualLeaveAppliesCustomGrantedDaysAndCarryover() {
        int currentYear = LocalDate.now().getYear();
        LocalDate start = LocalDate.of(currentYear, 10, 1);

        User staff = User.builder().id(501L).fullName("Nhân viên C").role(UserRole.STAFF.value()).status(AccountStatus.ACTIVE).build();
        EmploymentProfile profile = EmploymentProfile.builder().userId(501L).employmentStatus(EmploymentStatus.ACTIVE)
                .startDate(start).build();
        AnnualLeavePeriod period = new AnnualLeavePeriod();
        period.setUserId(501L);
        period.setLeaveYear(currentYear);

        when(employmentProfileRepository.findByUserId(501L)).thenReturn(Optional.of(profile));
        when(periodRepository.findByUserIdAndLeaveYear(501L, currentYear)).thenReturn(Optional.of(period));
        when(dayRepository.countReservedAnnualDays(501L, currentYear, null)).thenReturn(2L);
        when(userRepository.findAll()).thenReturn(List.of(staff));
        when(periodRepository.findByLeaveYear(currentYear)).thenReturn(List.of(period));

        var overview = annualLeaveService.upsertEmployeeAnnualLeave(
                501L, currentYear, start, "NORMAL", 3, 6, 2, 1, null, "Thỏa thuận bổ sung phép", 1304L);

        assertThat(overview.grantedDays()).isEqualTo(6);
        assertThat(overview.carryoverDays()).isEqualTo(2);
        assertThat(overview.adjustmentDays()).isEqualTo(1);
        assertThat(overview.totalDays()).isEqualTo(9);
        assertThat(overview.availableDays()).isEqualTo(7);
        assertThat(overview.autoInitialized()).isFalse();
    }
}
