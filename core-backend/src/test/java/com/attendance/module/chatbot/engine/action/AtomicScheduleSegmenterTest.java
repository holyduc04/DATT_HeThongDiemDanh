package com.attendance.module.chatbot.engine.action;

import com.attendance.enums.AccountStatus;
import com.attendance.module.leave.model.PublicHoliday;
import com.attendance.module.leave.repository.PublicHolidayRepository;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AtomicScheduleSegmenterTest {

    @Mock
    private UserShiftScheduleRepository scheduleRepository;

    @Mock
    private PublicHolidayRepository holidayRepository;

    @Mock
    private WorkingDayService workingDayService;

    @InjectMocks
    private AtomicScheduleSegmenter segmenter;

    private Long userId = 100L;
    private Shift morningShift;

    @BeforeEach
    void setUp() {
        morningShift = new Shift();
        morningShift.setId(1L);
        morningShift.setShiftName("Ca sáng");
        morningShift.setIsOvernight(false);
    }

    @Test
    @DisplayName("Đục lỗ: Nghỉ T2 đến T4 nhưng T3 không có lịch ca (nghỉ xoay vòng) -> Chỉ trừ 2 ngày phép")
    void testHolePunching_ShiftScheduleGap() {
        // Thứ 2: 2026-11-16
        // Thứ 3: 2026-11-17 (Không có ca)
        // Thứ 4: 2026-11-18
        LocalDate monday = LocalDate.of(2026, 11, 16);
        LocalDate tuesday = LocalDate.of(2026, 11, 17);
        LocalDate wednesday = LocalDate.of(2026, 11, 18);

        UserShiftSchedule schedMon = new UserShiftSchedule();
        schedMon.setScheduleDate(Date.valueOf(monday));
        schedMon.setShift(morningShift);

        UserShiftSchedule schedWed = new UserShiftSchedule();
        schedWed.setScheduleDate(Date.valueOf(wednesday));
        schedWed.setShift(morningShift);

        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(userId), eq(Date.valueOf(monday)), eq(Date.valueOf(wednesday))))
                .thenReturn(List.of(schedMon, schedWed));
        when(holidayRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());

        SlicingResult result = segmenter.slice(userId, monday, wednesday);

        assertNotNull(result);
        assertEquals(3, result.getTotalCalendarDays());
        assertEquals(2, result.getActualDeductibleDays(), "Thực tế chỉ trừ 2 ngày phép vì T3 là ngày nghỉ ca");
        assertTrue(result.hasHoles());
        assertTrue(result.getExemptDates().contains(tuesday));
        assertTrue(result.getExemptExplanation().contains("Nghỉ ca xoay vòng"));

        List<AtomicDaySlice> slices = result.getSlices();
        assertEquals(3, slices.size());
        assertEquals(AtomicDaySlice.SliceType.WORKING_DAY, slices.get(0).getType());
        assertEquals(AtomicDaySlice.SliceType.EXEMPT_NO_SHIFT, slices.get(1).getType());
        assertEquals(AtomicDaySlice.SliceType.WORKING_DAY, slices.get(2).getType());
    }

    @Test
    @DisplayName("Đục lỗ do ngày lễ: Trùng ngày lễ quốc khánh -> Miễn trừ không trừ phép")
    void testHolePunching_PublicHoliday() {
        LocalDate start = LocalDate.of(2026, 9, 1);
        LocalDate end = LocalDate.of(2026, 9, 3);

        PublicHoliday holiday = new PublicHoliday();
        holiday.setId(1L);
        holiday.setHolidayName("Quốc khánh 2/9");
        holiday.setStartDate(LocalDate.of(2026, 9, 2));
        holiday.setEndDate(LocalDate.of(2026, 9, 2));
        holiday.setStatus(AccountStatus.ACTIVE);

        when(holidayRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of(holiday));

        // Chưa có lịch ca phân bổ -> fallback sang workingDayService
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);

        SlicingResult result = segmenter.slice(userId, start, end);

        assertNotNull(result);
        assertEquals(3, result.getTotalCalendarDays());
        assertEquals(2, result.getActualDeductibleDays(), "Ngày 2/9 là ngày lễ nên chỉ trừ 2 ngày phép");
        assertTrue(result.hasHoles());
        assertTrue(result.getExemptDates().contains(LocalDate.of(2026, 9, 2)));
        assertTrue(result.getExemptExplanation().contains("Quốc khánh 2/9"));
    }

    @Test
    @DisplayName("Ngoại lệ: Toàn bộ khoảng thời gian yêu cầu đều là ngày nghỉ ca -> isAllHoles = true")
    void testHolePunching_AllHoles() {
        LocalDate sunday = LocalDate.of(2026, 11, 15);
        when(holidayRepository.findAllByOrderByStartDateAsc()).thenReturn(List.of());
        when(workingDayService.isWorkingDay(sunday)).thenReturn(false);

        SlicingResult result = segmenter.slice(userId, sunday, sunday);

        assertNotNull(result);
        assertEquals(1, result.getTotalCalendarDays());
        assertEquals(0, result.getActualDeductibleDays());
        assertTrue(result.isAllHoles());
    }
}
