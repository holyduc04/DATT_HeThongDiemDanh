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
}
