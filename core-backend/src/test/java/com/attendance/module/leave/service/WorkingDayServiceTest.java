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
        var holidayRepo = mock(com.attendance.module.leave.repository.PublicHolidayRepository.class);
        var holidayService = new PublicHolidayService(holidayRepo);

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

        when(holidayRepo.saveAll(org.mockito.ArgumentMatchers.anyList())).thenAnswer(inv -> inv.getArgument(0));

        // 1. Quy chế OT chung KHÔNG được sinh nhầm bản ghi nghỉ lễ
        List<com.attendance.module.leave.model.PublicHoliday> ignored = holidayService.syncFromPolicy(genericOtPolicy);
        assertTrue(ignored.isEmpty(), "Quy chế OT chung không được tạo nhầm dòng trong public_holidays");

        // 2. Thông báo nghỉ Lễ Quốc Khánh sinh đúng 1 bản ghi gắn sourcePolicyId = 20L
        List<com.attendance.module.leave.model.PublicHoliday> synced = holidayService.syncFromPolicy(nationalDayNotice);
        assertEquals(1, synced.size());
        com.attendance.module.leave.model.PublicHoliday h = synced.get(0);
        assertEquals(20L, h.getSourcePolicyId());
        assertEquals(LocalDate.of(2026, 9, 2), h.getStartDate());
        assertEquals(LocalDate.of(2026, 9, 3), h.getEndDate());
        assertEquals(2, h.getTotalDays());

        // 3. WorkingDayService trừ 2 ngày lễ khỏi số ngày công chuẩn tháng 9/2026 (22 ngày T2-T6 -> còn 20 ngày công chuẩn)
        PolicyRepository policyRepo = mock(PolicyRepository.class);
        when(policyRepo.findAll()).thenReturn(List.of());
        when(holidayRepo.findAllByOrderByStartDateAsc()).thenReturn(synced);
        WorkingDayService workingDayService = new WorkingDayService("1,2,3,4,5", policyRepo, holidayRepo);

        assertTrue(workingDayService.findActiveHoliday(LocalDate.of(2026, 9, 2)).isPresent());
        assertFalse(workingDayService.isEffectiveWorkingDay(LocalDate.of(2026, 9, 2)), "Ngày nghỉ lễ không tính vào ngày phải đi làm");
        assertEquals(20, workingDayService.countWorkingDaysInMonth(9, 2026), "Tháng 9/2026 (22 T2-T6 trừ 2 ngày lễ) phải còn 20 ngày công chuẩn");
    }
}
