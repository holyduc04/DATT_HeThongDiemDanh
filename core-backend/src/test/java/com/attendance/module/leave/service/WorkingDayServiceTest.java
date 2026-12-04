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
    @DisplayName("Thông báo HR làm Thứ 7 theo ngày cụ thể chỉ áp dụng đúng các ngày Thứ 7 trong tháng đó")
    void policyExplicitSaturdayDatesApplyOnlyToThoseDates() {
        Policy decSatNotice = Policy.builder()
                .id(10L)
                .title("Thông báo lịch làm việc Thứ 7 tháng 12/2026")
                .content("Toàn bộ nhân viên đi làm vào các ngày Thứ 7: 05/12/2026 và 19/12/2026.")
                .effectiveFrom(LocalDate.of(2026, 12, 1))
                .effectiveTo(LocalDate.of(2026, 12, 31))
                .isActive(true)
                .build();

        PolicyRepository policyRepo = mock(PolicyRepository.class);
        when(policyRepo.findAll()).thenReturn(List.of(decSatNotice));
        WorkingDayService service = new WorkingDayService("1,2,3,4,5", policyRepo);

        assertTrue(service.isWorkingDay(LocalDate.of(2026, 12, 5)), "Thứ 7 ngày 05/12 nằm trong thông báo phải là ngày làm việc");
        assertFalse(service.isWorkingDay(LocalDate.of(2026, 12, 12)), "Thứ 7 ngày 12/12 không nằm trong thông báo phải là ngày nghỉ");
        assertTrue(service.isWorkingDay(LocalDate.of(2026, 12, 19)), "Thứ 7 ngày 19/12 nằm trong thông báo phải là ngày làm việc");
        assertFalse(service.isWorkingDay(LocalDate.of(2026, 12, 6)), "Chủ Nhật vẫn luôn là ngày nghỉ");
        assertFalse(service.isWorkingDay(LocalDate.of(2027, 1, 2)), "Sang tháng 01/2027 thông báo hết hiệu lực -> Thứ 7 quay về nghỉ");
        // 23 ngày T2-T6 + 2 ngày Thứ 7 = 25 ngày công chuẩn tháng 12/2026
        assertEquals(25, service.countWorkingDaysInMonth(12, 2026));
    }

    @Test
    @DisplayName("Thông báo HR làm Thứ 7 theo tuần trong tháng (VD: tuần 1 và tuần 3 tháng 12/2026)")
    void policySaturdayByWeeksOfMonth() {
        Policy weekNotice = Policy.builder()
                .id(11L)
                .title("Thông báo lịch làm Thứ 7 tháng 12/2026")
                .content("Trong tháng 12/2026, công ty làm việc vào Thứ 7 tuần 1 và 3.")
                .effectiveFrom(LocalDate.of(2026, 12, 1))
                .effectiveTo(LocalDate.of(2026, 12, 31))
                .isActive(true)
                .build();

        PolicyRepository policyRepo = mock(PolicyRepository.class);
        when(policyRepo.findAll()).thenReturn(List.of(weekNotice));
        WorkingDayService service = new WorkingDayService("1,2,3,4,5", policyRepo);

        assertTrue(service.isWorkingDay(LocalDate.of(2026, 12, 5)), "Thứ 7 tuần 1 (05/12) là ngày làm việc");
        assertFalse(service.isWorkingDay(LocalDate.of(2026, 12, 12)), "Thứ 7 tuần 2 (12/12) là ngày nghỉ");
        assertTrue(service.isWorkingDay(LocalDate.of(2026, 12, 19)), "Thứ 7 tuần 3 (19/12) là ngày làm việc");
        assertFalse(service.isWorkingDay(LocalDate.of(2026, 12, 26)), "Thứ 7 tuần 4 (26/12) là ngày nghỉ");
    }

    @Test
    @DisplayName("Liên kết source_policy_id: đồng bộ Thông báo nghỉ lễ sang public_holidays, bỏ qua quy chế OT thường và trừ ngày lễ khỏi công chuẩn tháng")
    void policyHolidayLinkAndEffectiveWorkingDayCalculation() {
        var calendarRepo = mock(com.attendance.module.leave.repository.CalendarExceptionRepository.class);
        var holidayService = new PublicHolidayService(calendarRepo);

        Policy nationalDayNotice = Policy.builder()
                .id(20L)
                .title("Thông báo lịch nghỉ Lễ Quốc Khánh 2026")
                .content("Toàn thể nhân viên được nghỉ hưởng nguyên lương từ ngày 02/09/2026 đến hết ngày 03/09/2026.")
                .effectiveFrom(LocalDate.of(2026, 8, 20))
                .isActive(true)
                .build();

        Policy genericOtPolicy = Policy.builder()
                .id(1L)
                .title("Quy chế Kiểm soát Thời gian Làm việc, Đi muộn và Làm thêm giờ (OT)")
                .content("Điều 5. Tiền lương làm thêm giờ vào các ngày Lễ, Tết có hưởng lương được tính bằng 300%.")
                .effectiveFrom(LocalDate.of(2026, 1, 1))
                .isActive(true)
                .build();

        when(calendarRepo.saveAll(org.mockito.ArgumentMatchers.anyList())).thenAnswer(inv -> inv.getArgument(0));

        // 1. Quy chế OT chung KHÔNG được sinh nhầm bản ghi nghỉ lễ
        List<com.attendance.module.leave.model.CalendarException> ignored = holidayService.syncFromPolicy(genericOtPolicy);
        assertTrue(ignored.isEmpty(), "Quy chế OT chung không được tạo nhầm dòng trong calendar_exceptions");

        // 2. Thông báo nghỉ Lễ Quốc Khánh sinh đúng 1 bản ghi gắn sourcePolicyId = 20L
        List<com.attendance.module.leave.model.CalendarException> synced = holidayService.syncFromPolicy(nationalDayNotice);
        assertEquals(1, synced.size());
        com.attendance.module.leave.model.CalendarException h = synced.get(0);
        assertEquals(20L, h.getSourcePolicyId());
        assertEquals(LocalDate.of(2026, 9, 2), h.getStartDate());
        assertEquals(LocalDate.of(2026, 9, 3), h.getEndDate());
        assertEquals(2, h.getTotalDays());

        // 3. WorkingDayService trừ 2 ngày lễ khỏi số ngày công chuẩn tháng 9/2026 (22 ngày T2-T6 -> còn 20 ngày công chuẩn)
        PolicyRepository policyRepo = mock(PolicyRepository.class);
        when(policyRepo.findAll()).thenReturn(List.of());
        when(calendarRepo.findByDayTypeOrderByStartDateAsc(com.attendance.enums.CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(synced);
        WorkingDayService workingDayService = new WorkingDayService("1,2,3,4,5", policyRepo, calendarRepo);

        assertTrue(workingDayService.findActiveHoliday(LocalDate.of(2026, 9, 2)).isPresent());
        assertFalse(workingDayService.isEffectiveWorkingDay(LocalDate.of(2026, 9, 2)), "Ngày nghỉ lễ không tính vào ngày phải đi làm");
        assertEquals(20, workingDayService.countWorkingDaysInMonth(9, 2026), "Tháng 9/2026 (22 T2-T6 trừ 2 ngày lễ) phải còn 20 ngày công chuẩn");
    }

    @Test
    @DisplayName("Tách thông báo theo câu (DocumentParserService) phân biệt rạch ròi ngày nghỉ lễ, ngày làm bù và bỏ qua ngày đi làm trở lại; WorkingDayService ưu tiên working_day_overrides")
    void sentenceLevelSeparationAndStructuredWorkingDayOverrides() {
        var parser = new com.attendance.module.chatbot.service.DocumentParserService();
        String announcement = """
                Thông báo nghỉ lễ Quốc Khánh 2026
                Toàn công ty được nghỉ lễ hưởng nguyên lương vào ngày 02/09/2026.
                Để bù lịch nghỉ, toàn bộ nhân viên đi làm bù vào Thứ 7 ngày 05/09/2026.
                Nhân viên đi làm trở lại bình thường vào ngày 03/09/2026.
                Ngoài ra, dịp 30/4 nghỉ lễ từ ngày 30 tháng 4 năm 2026 đến hết ngày 3 tháng 5 năm 2026.
                """;

        var result = parser.extractScheduleEventsBySentence(announcement, 2026);
        assertEquals(2, result.holidays().size(), "Chỉ được nhận diện 2 kỳ nghỉ lễ, không dính 03/09 hay 05/09");
        assertEquals(LocalDate.of(2026, 9, 2), result.holidays().get(0).startDate());
        assertEquals(LocalDate.of(2026, 9, 2), result.holidays().get(0).endDate());
        assertEquals(LocalDate.of(2026, 4, 30), result.holidays().get(1).startDate());
        assertEquals(LocalDate.of(2026, 5, 3), result.holidays().get(1).endDate());

        assertEquals(1, result.workingDayOverrides().size(), "Chỉ 05/09 là ngày đi làm bù");
        assertEquals(LocalDate.of(2026, 9, 5), result.workingDayOverrides().get(0).workDate());
        assertEquals(Boolean.TRUE, result.workingDayOverrides().get(0).isWorkingDay());

        // WorkingDayService đọc trực tiếp từ calendar_exceptions (không cần parse text)
        var calendarRepo = mock(com.attendance.module.leave.repository.CalendarExceptionRepository.class);
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, LocalDate.of(2026, 9, 5))).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Làm bù Thứ 7")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(LocalDate.of(2026, 9, 5))
                        .endDate(LocalDate.of(2026, 9, 5))
                        .status(com.attendance.enums.AccountStatus.ACTIVE)
                        .sourcePolicyId(88L)
                        .build()
        ));
        WorkingDayService workingDayService = new WorkingDayService("1,2,3,4,5");
        org.springframework.test.util.ReflectionTestUtils.setField(workingDayService, "calendarExceptionRepository", calendarRepo);
        assertTrue(workingDayService.isWorkingDay(LocalDate.of(2026, 9, 5)), "Thứ 7 có trong working_day_overrides phải là ngày làm việc");
        assertFalse(workingDayService.isWorkingDay(LocalDate.of(2026, 9, 12)), "Thứ 7 không có override vẫn là ngày nghỉ");
    }

    @Test
    @DisplayName("Nhận diện câu Nghỉ hoán đổi (isWorkingDay=false) vs Đi làm bù (isWorkingDay=true) và giữ nguyên tổng công chuẩn tháng khi hoán đổi")
    void swapOffAndMakeupWorkdayBalanceMonthlyNominalDays() {
        var parser = new com.attendance.module.chatbot.service.DocumentParserService();
        String announcement = """
                Thông báo hoán đổi ngày làm việc tháng 5/2026
                Toàn công ty nghỉ hoán đổi vào Thứ 6 ngày 08/05/2026.
                Nhân viên đi làm bù vào Thứ 7 ngày 09/05/2026.
                """;
        var result = parser.extractScheduleEventsBySentence(announcement, 2026);
        assertTrue(result.holidays().isEmpty(), "Nghỉ hoán đổi không phải ngày lễ 300%");
        assertEquals(2, result.workingDayOverrides().size());
        assertEquals(LocalDate.of(2026, 5, 8), result.workingDayOverrides().get(0).workDate());
        assertEquals(Boolean.FALSE, result.workingDayOverrides().get(0).isWorkingDay());
        assertEquals(LocalDate.of(2026, 5, 9), result.workingDayOverrides().get(1).workDate());
        assertEquals(Boolean.TRUE, result.workingDayOverrides().get(1).isWorkingDay());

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
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, LocalDate.of(2026, 5, 9))).thenReturn(List.of(
                com.attendance.module.leave.model.CalendarException.builder()
                        .title("Đi làm bù Thứ 7")
                        .dayType(com.attendance.enums.CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                        .startDate(LocalDate.of(2026, 5, 9))
                        .endDate(LocalDate.of(2026, 5, 9))
                        .status(com.attendance.enums.AccountStatus.ACTIVE)
                        .build()
        ));

        WorkingDayService baselineService = new WorkingDayService("1,2,3,4,5");
        WorkingDayService swapService = new WorkingDayService("1,2,3,4,5");
        org.springframework.test.util.ReflectionTestUtils.setField(swapService, "calendarExceptionRepository", calendarRepo);

        assertFalse(swapService.isWorkingDay(LocalDate.of(2026, 5, 8)), "Thứ 6 nghỉ hoán đổi không tính là ngày làm việc");
        assertTrue(swapService.isWorkingDay(LocalDate.of(2026, 5, 9)), "Thứ 7 làm bù tính là ngày làm việc");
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
