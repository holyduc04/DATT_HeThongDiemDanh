package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.schedule.model.Shift;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EffectiveDayRuleServiceTest {

    @Mock
    private CalendarExceptionRepository calendarExceptionRepository;

    private WorkingDayService workingDayService;
    private EffectiveDayRuleService service;

    private Shift dayShift;
    private Shift nightShift;

    @BeforeEach
    void setUp() {
        // WorkingDayService không inject repo để hành xử thuần theo T2..T6 (tránh lệ thuộc override cũ)
        workingDayService = new WorkingDayService("1,2,3,4,5");
        service = new EffectiveDayRuleService(calendarExceptionRepository, workingDayService);

        dayShift = Shift.builder()
                .id(10L)
                .shiftCode("HC")
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(17, 0))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 0))
                .breakDurationMinutes(60)
                .isOvernight(false)
                .build();

        nightShift = Shift.builder()
                .id(20L)
                .shiftCode("DEM")
                .shiftName("Ca đêm")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0))
                .breakDurationMinutes(0)
                .isOvernight(true)
                .build();
    }

    private User buildUser(Long userId, Long branchId, Long departmentId) {
        Branch branch = branchId != null ? Branch.builder().id(branchId).branchName("CN-" + branchId).build() : null;
        Department dept = departmentId != null ? Department.builder().id(departmentId).departmentName("PB-" + departmentId).build() : null;
        return User.builder()
                .id(userId)
                .fullName("User " + userId)
                .branch(branch)
                .departmentEntity(dept)
                .build();
    }

    @Test
    @DisplayName("Ngày thường không có exception: 08:00-17:00, nghỉ trưa 12:00-13:00 -> base=480, required=480, excused=0")
    void normalWorkdayWithoutException() {
        LocalDate wednesday = LocalDate.of(2026, 4, 15);
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());

        EffectiveDayRule rule = service.resolve(1L, 100L, wednesday, dayShift);

        assertThat(rule.exceptionId()).isNull();
        assertThat(rule.isWorkingDay()).isTrue();
        assertThat(rule.countsInNominalWorkdays()).isTrue();
        assertThat(rule.effectiveStart()).isEqualTo(LocalTime.of(8, 0));
        assertThat(rule.effectiveEnd()).isEqualTo(LocalTime.of(17, 0));
        assertThat(rule.baseMinutes()).isEqualTo(480L);
        assertThat(rule.requiredMinutes()).isEqualTo(480L);
        assertThat(rule.excusedMinutes()).isEqualTo(0L);
        assertThat(rule.excusePayRate()).isEqualByComparingTo("1.00");
        assertThat(rule.otDayType()).isEqualTo("WORKDAY");
        assertThat(rule.provenanceSignature())
                .isEqualTo("NONE|true|true|08:00|17:00|1.00|WORKDAY|false|false|false");

        int worked = service.calculateRegularWorkedMinutes(
                wednesday,
                LocalDateTime.of(2026, 4, 15, 8, 0),
                LocalDateTime.of(2026, 4, 15, 17, 0),
                dayShift,
                rule
        );
        assertThat(worked).isEqualTo(480);
        assertThat(service.calculatePaidMinutes(rule, worked)).isEqualTo(480L);
        assertThat(service.calculateLateMinutes(wednesday, LocalDateTime.of(2026, 4, 15, 8, 0), rule, 5)).isEqualTo(0);
        assertThat(service.calculateEarlyMinutes(wednesday, LocalDateTime.of(2026, 4, 15, 17, 0), rule)).isEqualTo(0);
    }

    @Test
    @DisplayName("Về sớm 15:00 nguyên lương (excusePayRate=1.00): đúng giờ, đi muộn 30p, làm quá 16:30 không OT, và vắng mặt")
    void earlyDismissalFullPayScenarios() {
        LocalDate friday = LocalDate.of(2026, 4, 17);
        CalendarException earlyOut = CalendarException.builder()
                .id(101L)
                .title("Về sớm 15:00 trước lễ")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(friday)
                .endDate(friday)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .overrideEndTime(LocalTime.of(15, 0))
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(earlyOut));

        EffectiveDayRule rule = service.resolve(1L, 100L, friday, dayShift);
        assertThat(rule.exceptionId()).isEqualTo(101L);
        assertThat(rule.effectiveStart()).isEqualTo(LocalTime.of(8, 0));
        assertThat(rule.effectiveEnd()).isEqualTo(LocalTime.of(15, 0));
        assertThat(rule.baseMinutes()).isEqualTo(480L);
        assertThat(rule.requiredMinutes()).isEqualTo(360L);
        assertThat(rule.excusedMinutes()).isEqualTo(120L);

        // 1. Làm 08:00-15:00 -> worked=360, paid=480, early=0
        int workedOnTime = service.calculateRegularWorkedMinutes(
                friday, LocalDateTime.of(2026, 4, 17, 8, 0), LocalDateTime.of(2026, 4, 17, 15, 0), dayShift, rule);
        assertThat(workedOnTime).isEqualTo(360);
        assertThat(service.calculatePaidMinutes(rule, workedOnTime)).isEqualTo(480L);
        assertThat(service.calculateEarlyMinutes(friday, LocalDateTime.of(2026, 4, 17, 15, 0), rule)).isEqualTo(0);

        // 2. Đi muộn 30p (08:30-15:00) -> worked=330, paid=450, late=30
        int workedLate = service.calculateRegularWorkedMinutes(
                friday, LocalDateTime.of(2026, 4, 17, 8, 30), LocalDateTime.of(2026, 4, 17, 15, 0), dayShift, rule);
        assertThat(workedLate).isEqualTo(330);
        assertThat(service.calculatePaidMinutes(rule, workedLate)).isEqualTo(450L);
        assertThat(service.calculateLateMinutes(friday, LocalDateTime.of(2026, 4, 17, 8, 30), rule, 5)).isEqualTo(30);

        // 3. Làm tới 16:30 không OT -> workedInWindow kẹp 360 -> paid=480 (không vượt 1.0 công)
        int workedOverstay = service.calculateRegularWorkedMinutes(
                friday, LocalDateTime.of(2026, 4, 17, 8, 0), LocalDateTime.of(2026, 4, 17, 16, 30), dayShift, rule);
        assertThat(workedOverstay).isEqualTo(360);
        assertThat(service.calculatePaidMinutes(rule, workedOverstay)).isEqualTo(480L);

        // 4. Vắng mặt -> không cộng khống excused -> paid=0
        assertThat(service.calculatePaidMinutes(rule, 0L)).isEqualTo(0L);
    }

    @Test
    @DisplayName("Làm nửa ngày sáng 08:00-12:00 (không cắt nghỉ trưa): required=240, excused=240, paid=480")
    void halfDayMorningWithoutBreakOverlap() {
        LocalDate thursday = LocalDate.of(2026, 4, 16);
        CalendarException halfDay = CalendarException.builder()
                .id(102L)
                .title("Làm nửa ngày sáng")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(thursday)
                .endDate(thursday)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .overrideStartTime(LocalTime.of(8, 0))
                .overrideEndTime(LocalTime.of(12, 0))
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(halfDay));

        EffectiveDayRule rule = service.resolve(1L, 100L, thursday, dayShift);
        assertThat(rule.baseMinutes()).isEqualTo(480L);
        assertThat(rule.requiredMinutes()).isEqualTo(240L);
        assertThat(rule.excusedMinutes()).isEqualTo(240L);

        int worked = service.calculateRegularWorkedMinutes(
                thursday, LocalDateTime.of(2026, 4, 16, 8, 0), LocalDateTime.of(2026, 4, 16, 12, 0), dayShift, rule);
        assertThat(worked).isEqualTo(240);
        assertThat(service.calculatePaidMinutes(rule, worked)).isEqualTo(480L);
    }

    @Test
    @DisplayName("Vào muộn 09:00 do mưa bão: required=420, excused=60, check-in 09:04 với grace 5p -> late=0")
    void lateStartDueToStorm() {
        LocalDate tuesday = LocalDate.of(2026, 4, 14);
        CalendarException lateStart = CalendarException.builder()
                .id(103L)
                .title("Vào muộn 09:00 mưa bão")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(tuesday)
                .endDate(tuesday)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .overrideStartTime(LocalTime.of(9, 0))
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(lateStart));

        EffectiveDayRule rule = service.resolve(1L, 100L, tuesday, dayShift);
        assertThat(rule.effectiveStart()).isEqualTo(LocalTime.of(9, 0));
        assertThat(rule.effectiveEnd()).isEqualTo(LocalTime.of(17, 0));
        assertThat(rule.requiredMinutes()).isEqualTo(420L);
        assertThat(rule.excusedMinutes()).isEqualTo(60L);

        assertThat(service.calculateLateMinutes(tuesday, LocalDateTime.of(2026, 4, 14, 9, 4), rule, 5)).isEqualTo(0);
        assertThat(service.calculateLateMinutes(tuesday, LocalDateTime.of(2026, 4, 14, 9, 6), rule, 5)).isEqualTo(6);
    }

    @Test
    @DisplayName("Nghỉ bão ngừng việc hưởng 70% (isWorkingDay=false, countsInNominalWorkdays=true, excusePayRate=0.70): paid=336")
    void stormSuspension70PercentPay() {
        LocalDate monday = LocalDate.of(2026, 4, 13);
        CalendarException storm = CalendarException.builder()
                .id(104L)
                .title("Ngừng việc bão số 3 hưởng 70%")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(monday)
                .endDate(monday)
                .isWorkingDay(false)
                .countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70"))
                .exemptAnnualLeave(true)
                .otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE)
                .build();
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(storm));

        EffectiveDayRule rule = service.resolve(1L, 100L, monday, dayShift);
        assertThat(rule.isWorkingDay()).isFalse();
        assertThat(rule.countsInNominalWorkdays()).isTrue();
        assertThat(rule.effectiveStart()).isNull();
        assertThat(rule.effectiveEnd()).isNull();
        assertThat(rule.baseMinutes()).isEqualTo(480L);
        assertThat(rule.requiredMinutes()).isEqualTo(0L);
        assertThat(service.calculatePaidMinutes(rule, 0L)).isEqualTo(336L);
    }

    @Test
    @DisplayName("Nghỉ lễ (HOLIDAY) & Nghỉ hoán đổi (REST_DAY): countsInNominalWorkdays=false, paid=0")
    void publicHolidayAndCompensatoryOff() {
        LocalDate holidayDate = LocalDate.of(2026, 4, 30);
        LocalDate swapOffDate = LocalDate.of(2026, 5, 2);

        CalendarException holiday = CalendarException.builder()
                .id(201L)
                .title("Ngày Giải phóng miền Nam 30/4")
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(holidayDate)
                .endDate(holidayDate)
                .isWorkingDay(false)
                .countsInNominalWorkdays(false)
                .excusePayRate(new BigDecimal("1.00"))
                .exemptAnnualLeave(true)
                .otDayType("HOLIDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        CalendarException swapOff = CalendarException.builder()
                .id(202L)
                .title("Nghỉ hoán đổi cầu lễ")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(swapOffDate)
                .endDate(swapOffDate)
                .isWorkingDay(false)
                .countsInNominalWorkdays(false)
                .excusePayRate(new BigDecimal("1.00"))
                .exemptAnnualLeave(true)
                .otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(holiday, swapOff));

        EffectiveDayRule holidayRule = service.resolve(1L, 100L, holidayDate, dayShift);
        assertThat(holidayRule.isWorkingDay()).isFalse();
        assertThat(holidayRule.countsInNominalWorkdays()).isFalse();
        assertThat(holidayRule.otDayType()).isEqualTo("HOLIDAY");
        assertThat(holidayRule.exemptAnnualLeave()).isTrue();
        assertThat(service.calculatePaidMinutes(holidayRule, 0L)).isEqualTo(0L);

        EffectiveDayRule swapRule = service.resolve(1L, 100L, swapOffDate, dayShift);
        assertThat(swapRule.isWorkingDay()).isFalse();
        assertThat(swapRule.countsInNominalWorkdays()).isFalse();
        assertThat(swapRule.otDayType()).isEqualTo("REST_DAY");
        assertThat(swapRule.exemptAnnualLeave()).isTrue();
        assertThat(service.calculatePaidMinutes(swapRule, 0L)).isEqualTo(0L);
    }

    @Test
    @DisplayName("Ca đêm 22:00-06:00 gặp ngoại lệ về sớm 15:00 -> bỏ qua override giờ, giữ nguyên ca đêm")
    void nightShiftIgnoresDaytimeOverride() {
        LocalDate friday = LocalDate.of(2026, 4, 17);
        CalendarException earlyOut = CalendarException.builder()
                .id(301L)
                .title("Về sớm 15:00 toàn công ty")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(friday)
                .endDate(friday)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .overrideEndTime(LocalTime.of(15, 0))
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();
        when(calendarExceptionRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(earlyOut));

        EffectiveDayRule rule = service.resolve(1L, 100L, friday, nightShift);
        assertThat(rule.effectiveStart()).isEqualTo(LocalTime.of(22, 0));
        assertThat(rule.effectiveEnd()).isEqualTo(LocalTime.of(6, 0));
        assertThat(rule.baseMinutes()).isEqualTo(480L);
        assertThat(rule.requiredMinutes()).isEqualTo(480L);
        assertThat(rule.excusedMinutes()).isEqualTo(0L);

        int worked = service.calculateRegularWorkedMinutes(
                friday,
                LocalDateTime.of(2026, 4, 17, 22, 0),
                LocalDateTime.of(2026, 4, 18, 6, 0),
                nightShift,
                rule
        );
        assertThat(worked).isEqualTo(480);
        assertThat(service.calculatePaidMinutes(rule, worked)).isEqualTo(480L);
        assertThat(service.calculateEarlyMinutes(friday, LocalDateTime.of(2026, 4, 18, 5, 30), rule)).isEqualTo(30);
    }

    @Test
    @DisplayName("Ưu tiên độ đặc hiệu: Toàn công ty (0) vs Chi nhánh Đà Nẵng (+1) vs Ca đêm Hà Nội (+5)")
    void specificityPrecedenceAcrossCompanyBranchAndShift() {
        LocalDate targetDate = LocalDate.of(2026, 4, 20);
        Long hanoiBranchId = 1L;
        Long danangBranchId = 2L;

        CalendarException companyWide = CalendarException.builder()
                .id(401L)
                .title("Toàn công ty về sớm 16:00")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(targetDate)
                .endDate(targetDate)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .overrideEndTime(LocalTime.of(16, 0))
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        CalendarException danangStormOff = CalendarException.builder()
                .id(402L)
                .title("Chi nhánh Đà Nẵng nghỉ bão hưởng 70%")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(targetDate)
                .endDate(targetDate)
                .branchId(danangBranchId)
                .isWorkingDay(false)
                .countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70"))
                .otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE)
                .build();

        CalendarException hanoiNightShiftRule = CalendarException.builder()
                .id(403L)
                .title("Ca đêm Hà Nội miễn phạt đi muộn")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(targetDate)
                .endDate(targetDate)
                .branchId(hanoiBranchId)
                .shiftId(nightShift.getId())
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("1.00"))
                .otDayType("WORKDAY")
                .waiveLate(true)
                .status(AccountStatus.ACTIVE)
                .build();

        assertThat(companyWide.specificityScore()).isEqualTo(0);
        assertThat(danangStormOff.specificityScore()).isEqualTo(1);
        assertThat(hanoiNightShiftRule.specificityScore()).isEqualTo(5);

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc())
                .thenReturn(List.of(companyWide, danangStormOff, hanoiNightShiftRule));

        // 1. Nhân viên Hà Nội ca hành chính -> ăn rule toàn công ty (score 0)
        User hanoiDayUser = buildUser(1L, hanoiBranchId, 10L);
        EffectiveDayRule hanoiDayRule = service.resolve(hanoiDayUser, targetDate, dayShift);
        assertThat(hanoiDayRule.exceptionId()).isEqualTo(401L);
        assertThat(hanoiDayRule.effectiveEnd()).isEqualTo(LocalTime.of(16, 0));

        // 2. Nhân viên Đà Nẵng ca hành chính -> ăn rule chi nhánh Đà Nẵng (score 1 > 0)
        User danangUser = buildUser(2L, danangBranchId, 20L);
        EffectiveDayRule danangRule = service.resolve(danangUser, targetDate, dayShift);
        assertThat(danangRule.exceptionId()).isEqualTo(402L);
        assertThat(danangRule.isWorkingDay()).isFalse();
        assertThat(danangRule.excusePayRate()).isEqualByComparingTo("0.70");

        // 3. Nhân viên Hà Nội ca đêm -> ăn rule Ca đêm Hà Nội (score 5 > 0)
        EffectiveDayRule hanoiNightRule = service.resolve(hanoiDayUser, targetDate, nightShift);
        assertThat(hanoiNightRule.exceptionId()).isEqualTo(403L);
        assertThat(hanoiNightRule.waiveLate()).isTrue();
        assertThat(service.calculateLateMinutes(targetDate, LocalDateTime.of(2026, 4, 20, 22, 45), hanoiNightRule, 5))
                .isEqualTo(0);
    }

    @Test
    @DisplayName("countNominalWorkdaysInMonth tính riêng chính xác theo từng chi nhánh")
    void countNominalWorkdaysInMonthPerBranch() {
        // Tháng 4/2026 có 22 ngày làm việc tiêu chuẩn (T2..T6)
        Long hanoiBranchId = 1L;
        Long danangBranchId = 2L;

        // Toàn công ty: nghỉ lễ 30/04 (countsInNominalWorkdays=false) -> còn 21 ngày
        CalendarException nationalHoliday = CalendarException.builder()
                .id(501L)
                .title("Nghỉ lễ 30/4")
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(LocalDate.of(2026, 4, 30))
                .endDate(LocalDate.of(2026, 4, 30))
                .isWorkingDay(false)
                .countsInNominalWorkdays(false)
                .otDayType("HOLIDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        // Riêng chi nhánh Đà Nẵng: nghỉ thêm 1 ngày địa phương 15/04 không tính vào mẫu số (countsInNominalWorkdays=false) -> còn 20 ngày
        CalendarException danangLocalOff = CalendarException.builder()
                .id(502L)
                .title("Đà Nẵng nghỉ hoán đổi 15/4")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(LocalDate.of(2026, 4, 15))
                .endDate(LocalDate.of(2026, 4, 15))
                .branchId(danangBranchId)
                .isWorkingDay(false)
                .countsInNominalWorkdays(false)
                .otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE)
                .build();

        // Riêng chi nhánh Hà Nội: đi làm bù Thứ 7 ngày 18/04 (countsInNominalWorkdays=true) -> thành 22 ngày
        CalendarException hanoiMakeupSaturday = CalendarException.builder()
                .id(503L)
                .title("Hà Nội làm bù Thứ 7")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(LocalDate.of(2026, 4, 18))
                .endDate(LocalDate.of(2026, 4, 18))
                .branchId(hanoiBranchId)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc())
                .thenReturn(List.of(nationalHoliday, danangLocalOff, hanoiMakeupSaturday));

        User hanoiUser = buildUser(1L, hanoiBranchId, 10L);
        User danangUser = buildUser(2L, danangBranchId, 20L);
        User hcmUser = buildUser(3L, 3L, 30L);

        assertThat(service.countNominalWorkdaysInMonth(hanoiUser, 4, 2026)).isEqualTo(22);
        assertThat(service.countNominalWorkdaysInMonth(danangUser, 4, 2026)).isEqualTo(20);
        assertThat(service.countNominalWorkdaysInMonth(hcmUser, 4, 2026)).isEqualTo(21);
    }

    @Test
    @DisplayName("Mô hình Overlay Stack (LIFO): Quyết định mới hơn nằm trên; cùng 1 Thông báo thì phạm vi hẹp thắng")
    void stackLifoLatestDecisionWinsAcrossScopesAndSamePolicyUsesSpecificity() {
        LocalDate saturday = LocalDate.of(2026, 12, 26);
        User branch1User = buildUser(1L, 1L, 10L);
        User branch2User = buildUser(2L, 2L, 20L);

        // 1. Quyết định cũ (Policy #12): Chi nhánh 1 đi làm Thứ 7
        CalendarException oldBranchWork = CalendarException.builder()
                .id(9L)
                .sourcePolicyId(12L)
                .title("Điều chỉnh ngày làm việc tháng 12/2026")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(saturday)
                .endDate(saturday)
                .branchId(1L)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        // 2. Quyết định mới hơn (Policy #13): Toàn công ty hủy lịch làm Thứ 7
        CalendarException newerCompanyCancel = CalendarException.builder()
                .id(11L)
                .sourcePolicyId(13L)
                .title("Hủy bỏ lịch làm việc ngày thứ 7")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(saturday)
                .endDate(saturday)
                .branchId(null)
                .isWorkingDay(false)
                .countsInNominalWorkdays(false)
                .otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc())
                .thenReturn(List.of(oldBranchWork, newerCompanyCancel));

        // LIFO: Quyết định mới hơn (id=11, Toàn công ty) phải thắng quyết định cũ hơn (id=9, Chi nhánh 1)
        EffectiveDayRule resolved = service.resolve(branch1User, saturday, dayShift);
        assertThat(resolved.exceptionId()).isEqualTo(11L);
        assertThat(resolved.isWorkingDay()).isFalse();

        // 3. Cùng 1 Thông báo (Policy #20) vừa có dòng Toàn công ty (id=21) vừa có ngoại lệ riêng Chi nhánh 2 (id=20)
        CalendarException samePolicyBranch = CalendarException.builder()
                .id(20L)
                .sourcePolicyId(20L)
                .title("Riêng Đà Nẵng nghỉ bão")
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(saturday)
                .endDate(saturday)
                .branchId(2L)
                .isWorkingDay(false)
                .countsInNominalWorkdays(true)
                .excusePayRate(new BigDecimal("0.70"))
                .otDayType("REST_DAY")
                .status(AccountStatus.ACTIVE)
                .build();
        CalendarException samePolicyCompany = CalendarException.builder()
                .id(21L)
                .sourcePolicyId(20L)
                .title("Toàn công ty đi làm")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(saturday)
                .endDate(saturday)
                .branchId(null)
                .isWorkingDay(true)
                .countsInNominalWorkdays(true)
                .otDayType("WORKDAY")
                .status(AccountStatus.ACTIVE)
                .build();

        when(calendarExceptionRepository.findAllByOrderByStartDateAsc())
                .thenReturn(List.of(oldBranchWork, newerCompanyCancel, samePolicyBranch, samePolicyCompany));

        // Cùng Policy #20: Chi nhánh 2 ăn ngoại lệ hẹp hơn (id=20), Chi nhánh 1 ăn Toàn công ty (id=21)
        EffectiveDayRule b2Rule = service.resolve(branch2User, saturday, dayShift);
        assertThat(b2Rule.exceptionId()).isEqualTo(20L);
        assertThat(b2Rule.isWorkingDay()).isFalse();
        assertThat(b2Rule.excusePayRate()).isEqualByComparingTo("0.70");

        EffectiveDayRule b1Rule = service.resolve(branch1User, saturday, dayShift);
        assertThat(b1Rule.exceptionId()).isEqualTo(21L);
        assertThat(b1Rule.isWorkingDay()).isTrue();
    }
}
