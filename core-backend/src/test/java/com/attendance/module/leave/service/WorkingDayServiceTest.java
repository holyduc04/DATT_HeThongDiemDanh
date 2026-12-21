package com.attendance.module.leave.service;

import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkingDayServiceTest {

    @Test
    @DisplayName("Mặc định chỉ làm Thứ 2 - Thứ 6; Thứ 7 và Chủ Nhật mặc định là ngày nghỉ")
    void defaultMondayToFridayOnly() {
        PolicyRepository policyRepo = mock(PolicyRepository.class);
        when(policyRepo.findAll()).thenReturn(List.of());
        WorkingDayService service = new WorkingDayService("1,2,3,4,5", policyRepo);

        assertTrue(service.isWorkingDay(LocalDate.of(2026, 12, 4)), "Thứ 6 phải là ngày làm việc");
        assertFalse(service.isWorkingDay(LocalDate.of(2026, 12, 5)), "Thứ 7 mặc định là ngày nghỉ");
        assertFalse(service.isWorkingDay(LocalDate.of(2026, 12, 6)), "Chủ Nhật mặc định là ngày nghỉ");
        // Tháng 12/2026 có 23 ngày từ Thứ 2 đến Thứ 6
        assertEquals(23, service.countWorkingDaysInMonth(12, 2026));
    }

    @Test
    @DisplayName("calendar_exceptions hỗ trợ COMPENSATORY_WORKDAY cho cả Thứ 7 lẫn Chủ Nhật (không hardcode Thứ 7)")
    void structuredOverridesWorkForBothSaturdayAndSunday() {
        var calendarRepo = mock(com.attendance.module.leave.repository.CalendarExceptionRepository.class);
        LocalDate saturday = LocalDate.of(2026, 12, 5);
        LocalDate sunday = LocalDate.of(2026, 12, 6);
        LocalDate otherSunday = LocalDate.of(2026, 12, 13);

        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, saturday)).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Đi làm bù")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(saturday).endDate(saturday)
                        .status(com.attendance.enums.AccountStatus.ACTIVE).build()
        ));
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, sunday)).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Đi làm bù Chủ Nhật")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(sunday).endDate(sunday)
                        .status(com.attendance.enums.AccountStatus.ACTIVE).build()
        ));

        WorkingDayService service = new WorkingDayService("1,2,3,4,5", null, calendarRepo);
        assertTrue(service.isWorkingDay(saturday), "Thứ 7 có COMPENSATORY_WORKDAY phải là ngày làm việc");
        assertTrue(service.isWorkingDay(sunday), "Chủ Nhật có COMPENSATORY_WORKDAY phải là ngày làm việc");
        assertFalse(service.isWorkingDay(otherSunday), "Chủ Nhật không có override vẫn là ngày nghỉ");
        assertEquals(25, service.countWorkingDaysInMonth(12, 2026));
    }

    @Test
    @DisplayName("Nghỉ hoán đổi (COMPENSATORY_OFF) + Đi làm bù (COMPENSATORY_WORKDAY) giữ nguyên tổng công chuẩn tháng")
    void swapOffAndMakeupWorkdayBalanceMonthlyNominalDays() {
        var calendarRepo = mock(com.attendance.module.leave.repository.CalendarExceptionRepository.class);
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, LocalDate.of(2026, 5, 8))).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Nghỉ hoán đổi")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_OFF)
                        .startDate(LocalDate.of(2026, 5, 8))
                        .endDate(LocalDate.of(2026, 5, 8))
                        .status(com.attendance.enums.AccountStatus.ACTIVE)
                        .build()
        ));
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, LocalDate.of(2026, 5, 10))).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Đi làm bù Chủ Nhật")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(LocalDate.of(2026, 5, 10))
                        .endDate(LocalDate.of(2026, 5, 10))
                        .status(com.attendance.enums.AccountStatus.ACTIVE)
                        .build()
        ));

        WorkingDayService baselineService = new WorkingDayService("1,2,3,4,5");
        WorkingDayService swapService = new WorkingDayService("1,2,3,4,5", null, calendarRepo);

        assertFalse(swapService.isWorkingDay(LocalDate.of(2026, 5, 8)), "Thứ 6 nghỉ hoán đổi không tính là ngày làm việc");
        assertTrue(swapService.isWorkingDay(LocalDate.of(2026, 5, 10)), "Chủ Nhật làm bù tính là ngày làm việc");
        assertEquals(baselineService.countWorkingDaysInMonth(5, 2026), swapService.countWorkingDaysInMonth(5, 2026),
                "Hoán đổi 1 ngày nghỉ lấy 1 ngày làm bù trong cùng tháng phải giữ nguyên tổng công chuẩn tháng");
    }

    @Test
    @DisplayName("Phân loại 7 trạng thái UserDayStatus theo lịch từng nhân viên: không báo nhầm ngày chưa phân ca là ngày nghỉ")
    void classifyUserDayCoversAllSevenStatesAndOverlayPrecedence() {
        var calendarRepo = mock(com.attendance.module.leave.repository.CalendarExceptionRepository.class);
        when(calendarRepo.findByDayTypeOrderByStartDateAsc(com.attendance.enums.CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .id(1L).title("Kỷ niệm thành lập Công ty")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.PUBLIC_HOLIDAY)
                        .startDate(LocalDate.of(2026, 12, 3)).endDate(LocalDate.of(2026, 12, 3))
                        .isRecurringYearly(false).status(com.attendance.enums.AccountStatus.ACTIVE).build()
        ));
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, LocalDate.of(2026, 12, 11))).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Nghỉ hoán đổi")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_OFF)
                        .startDate(LocalDate.of(2026, 12, 11)).endDate(LocalDate.of(2026, 12, 11))
                        .status(com.attendance.enums.AccountStatus.ACTIVE).build()
        ));
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, LocalDate.of(2026, 12, 12))).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Đi làm bù Thứ 7")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(LocalDate.of(2026, 12, 12)).endDate(LocalDate.of(2026, 12, 12))
                        .status(com.attendance.enums.AccountStatus.ACTIVE).build()
        ));

        WorkingDayService service = new WorkingDayService("1,2,3,4,5", null, calendarRepo);

        // 1. PUBLIC_HOLIDAY (ghi đè kể cả khi có ca)
        var hol = service.classifyUserDay(LocalDate.of(2026, 12, 3), true, true, false);
        assertEquals(WorkingDayService.UserDayStatus.PUBLIC_HOLIDAY, hol.status());
        assertTrue(hol.isDayOff());

        // 2. SWAP_OFF (ghi đè kể cả khi có ca)
        var swap = service.classifyUserDay(LocalDate.of(2026, 12, 11), true, true, false);
        assertEquals(WorkingDayService.UserDayStatus.SWAP_OFF, swap.status());
        assertTrue(swap.isDayOff());

        // 3. APPROVED_LEAVE
        var leave = service.classifyUserDay(LocalDate.of(2026, 12, 1), true, true, true);
        assertEquals(WorkingDayService.UserDayStatus.APPROVED_LEAVE, leave.status());
        assertTrue(leave.isDayOff());

        // 4. ASSIGNED_WORKDAY (trên ngày làm bù Thứ 7)
        var assignedMakeup = service.classifyUserDay(LocalDate.of(2026, 12, 12), true, true, false);
        assertEquals(WorkingDayService.UserDayStatus.ASSIGNED_WORKDAY, assignedMakeup.status());
        assertFalse(assignedMakeup.isDayOff());
        assertTrue(assignedMakeup.isMakeupWorkday());

        // 5. ROTATING_SHIFT_OFF (đã phân ca tuần đó nhưng không có ca ngày này -> KHÔNG ép đi làm bù)
        var rotatingOff = service.classifyUserDay(LocalDate.of(2026, 12, 12), false, true, false);
        assertEquals(WorkingDayService.UserDayStatus.ROTATING_SHIFT_OFF, rotatingOff.status());
        assertTrue(rotatingOff.isDayOff());

        // 6. UNSCHEDULED_WORKDAY (tuần sau chưa phân ca -> Thứ 2 KHÔNG phải ngày nghỉ!)
        var unscheduled = service.classifyUserDay(LocalDate.of(2026, 11, 30), false, false, false);
        assertEquals(WorkingDayService.UserDayStatus.UNSCHEDULED_WORKDAY, unscheduled.status());
        assertFalse(unscheduled.isDayOff());

        // 7. WEEKLY_REST (tuần sau chưa phân ca -> Chủ nhật là ngày nghỉ hàng tuần)
        var weeklyRest = service.classifyUserDay(LocalDate.of(2026, 12, 6), false, false, false);
        assertEquals(WorkingDayService.UserDayStatus.WEEKLY_REST, weeklyRest.status());
        assertTrue(weeklyRest.isDayOff());

        // 8. Kiểm tra layerStack bóc tầng: ngày 03/12 vừa là PUBLIC_HOLIDAY, vừa có APPROVED_LEAVE, vừa có ca gốc 08:00-17:00
        var stacked = service.classifyUserDay(LocalDate.of(2026, 12, 3), false, false, true, "Ca hành chính (08:00 - 17:00)");
        assertEquals(3, stacked.layers().size());
        assertEquals("PUBLIC_HOLIDAY", stacked.layers().get(0).layer());
        assertTrue(stacked.layers().get(0).effective());
        assertEquals("APPROVED_LEAVE", stacked.layers().get(1).layer());
        assertFalse(stacked.layers().get(1).effective());
        assertEquals("UNSCHEDULED_WORKDAY", stacked.layers().get(2).layer());
        assertFalse(stacked.layers().get(2).effective());
        assertTrue(stacked.layers().get(2).detail().contains("Ca hành chính (08:00 - 17:00)"));
    }
}
