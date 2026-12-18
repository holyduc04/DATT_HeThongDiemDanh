package com.attendance.module.chatbot.engine.action;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.contract.LeaveRequestContract;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.leave.service.PublicHolidayService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.model.Policy;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MultiRangeLeaveActionTest {

    @Test
    void multiRangeWithWorkingWednesdayAndHolidayThursdaySplitsIntoTwoTrimmedSegments() {
        // Tuần 30/11/2026 (Thứ 2) -> 04/12/2026 (Thứ 6)
        // Xin nghỉ T2-T3 (30/11..01/12), T4 (02/12) đi làm, T5-T6 (03/12..04/12) xin nghỉ, nhưng T5 (03/12) có thông báo nghỉ lễ!
        LocalDate mon = LocalDate.of(2026, 11, 30);
        LocalDate tue = LocalDate.of(2026, 12, 1);
        LocalDate wed = LocalDate.of(2026, 12, 2);
        LocalDate thu = LocalDate.of(2026, 12, 3);
        LocalDate fri = LocalDate.of(2026, 12, 4);

        CalendarException thuHoliday = CalendarException.builder()
                .id(101L)
                .title("Thông báo nghỉ lễ đột xuất 03/12")
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(thu)
                .endDate(thu)
                .totalDays(1)
                .payMultiplier(new BigDecimal("3.00"))
                .isRecurringYearly(false)
                .status(AccountStatus.ACTIVE)
                .sourcePolicyId(55L)
                .build();

        UserShiftScheduleRepository scheduleRepo = mock(UserShiftScheduleRepository.class);
        when(scheduleRepo.findByUserIdAndScheduleDateBetween(eq(1L), any(Date.class), any(Date.class)))
                .thenReturn(List.of());

        CalendarExceptionRepository holidayRepo = mock(CalendarExceptionRepository.class);
        when(holidayRepo.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY))
                .thenReturn(List.of(thuHoliday));

        WorkingDayService workingDayService = mock(WorkingDayService.class);
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenAnswer(inv -> {
            LocalDate d = inv.getArgument(0);
            int dow = d.getDayOfWeek().getValue();
            return dow >= 1 && dow <= 5;
        });

        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        when(annualLeaveService.balance(1L, 2026))
                .thenReturn(new AnnualLeaveService.Balance(2026, 0, 12, 0, 0, 0, 10));

        EmployeeRequestRepository leaveRepo = mock(EmployeeRequestRepository.class);
        when(leaveRepo.countOverlappingRequests(eq(1L), anyCollection(), any(Date.class), any(Date.class))).thenReturn(0L);

        AtomicScheduleSegmenter segmenter = new AtomicScheduleSegmenter(scheduleRepo, holidayRepo, workingDayService);
        ActionDependencyEvaluator evaluator = new ActionDependencyEvaluator(scheduleRepo, annualLeaveService, leaveRepo, segmenter);
        LeaveRequestContract contract = new LeaveRequestContract(evaluator);

        User user = new User();
        user.setId(1L);

        // Người dùng nói: "Xin nghỉ cả tuần từ 30/11 đến 04/12, trừ thứ 4 (02/12) tôi vẫn đi làm"
        Map<String, Object> slots = Map.of(
                "startDate", mon.toString(),
                "endDate", fri.toString(),
                "excludedDates", List.of(wed.toString()),
                "reason", "Việc gia đình"
        );

        ActionEvaluationResult result = contract.evaluatePrerequisites(user, slots);
        assertTrue(result.valid());
        assertFalse(result.noActionNeeded());
        assertEquals(3, result.enrichedSlots().get("workingDays"));
        assertEquals(2, result.enrichedSlots().get("segmentCount"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> segments = (List<Map<String, Object>>) result.enrichedSlots().get("effectiveSegments");
        assertEquals(2, segments.size());
        assertEquals(mon.toString(), segments.get(0).get("startDate"));
        assertEquals(tue.toString(), segments.get(0).get("endDate"));
        assertEquals(2, segments.get(0).get("deductibleDays"));

        // Khoảng 2 [T5..T6] bị cắt gọn T5 (lễ) -> chỉ còn đúng T6 (1 ngày)!
        assertEquals(fri.toString(), segments.get(1).get("startDate"));
        assertEquals(fri.toString(), segments.get(1).get("endDate"));
        assertEquals(1, segments.get(1).get("deductibleDays"));
    }

    @Test
    void requestingLeaveSolelyOnPublicHolidayReturnsNoActionNeededAndProtectsBalance() {
        LocalDate thu = LocalDate.of(2026, 12, 3);
        CalendarException thuHoliday = CalendarException.builder()
                .id(102L)
                .title("Nghỉ lễ 03/12")
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(thu)
                .endDate(thu)
                .totalDays(1)
                .isRecurringYearly(false)
                .status(AccountStatus.ACTIVE)
                .build();

        UserShiftScheduleRepository scheduleRepo = mock(UserShiftScheduleRepository.class);
        when(scheduleRepo.findByUserIdAndScheduleDateBetween(eq(1L), any(Date.class), any(Date.class))).thenReturn(List.of());
        CalendarExceptionRepository holidayRepo = mock(CalendarExceptionRepository.class);
        when(holidayRepo.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY))
                .thenReturn(List.of(thuHoliday));
        WorkingDayService workingDayService = mock(WorkingDayService.class);
        when(workingDayService.isWorkingDay(thu)).thenReturn(true);
        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        when(annualLeaveService.balance(1L, 2026))
                .thenReturn(new AnnualLeaveService.Balance(2026, 0, 12, 0, 0, 0, 5));
        EmployeeRequestRepository leaveRepo = mock(EmployeeRequestRepository.class);

        AtomicScheduleSegmenter segmenter = new AtomicScheduleSegmenter(scheduleRepo, holidayRepo, workingDayService);
        ActionDependencyEvaluator evaluator = new ActionDependencyEvaluator(scheduleRepo, annualLeaveService, leaveRepo, segmenter);
        LeaveRequestContract contract = new LeaveRequestContract(evaluator);

        User user = new User();
        user.setId(1L);

        ActionEvaluationResult result = contract.evaluatePrerequisites(user, Map.of(
                "startDate", thu.toString(),
                "endDate", thu.toString(),
                "reason", "Nghỉ việc riêng"
        ));

        assertTrue(result.noActionNeeded());
        assertEquals(0, result.enrichedSlots().get("workingDays"));
        assertTrue(result.advisoryFactText().contains("không cần phải nộp đơn"));
    }

    @Test
    void partialBalanceAcrossTwoSegmentsAssignsPaidFirstAndUnpaidSecond() {
        LocalDate mon = LocalDate.of(2026, 11, 30);
        LocalDate tue = LocalDate.of(2026, 12, 1);
        LocalDate fri = LocalDate.of(2026, 12, 4);

        UserShiftScheduleRepository scheduleRepo = mock(UserShiftScheduleRepository.class);
        when(scheduleRepo.findByUserIdAndScheduleDateBetween(eq(1L), any(Date.class), any(Date.class))).thenReturn(List.of());
        CalendarExceptionRepository holidayRepo = mock(CalendarExceptionRepository.class);
        when(holidayRepo.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(List.of());
        WorkingDayService workingDayService = mock(WorkingDayService.class);
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        // Chỉ còn đúng 2 ngày phép năm, xin tổng 3 ngày qua 2 đoạn
        when(annualLeaveService.balance(1L, 2026))
                .thenReturn(new AnnualLeaveService.Balance(2026, 0, 12, 0, 0, 10, 2));
        EmployeeRequestRepository leaveRepo = mock(EmployeeRequestRepository.class);
        when(leaveRepo.countOverlappingRequests(eq(1L), anyCollection(), any(Date.class), any(Date.class))).thenReturn(0L);

        AtomicScheduleSegmenter segmenter = new AtomicScheduleSegmenter(scheduleRepo, holidayRepo, workingDayService);
        ActionDependencyEvaluator evaluator = new ActionDependencyEvaluator(scheduleRepo, annualLeaveService, leaveRepo, segmenter);
        LeaveRequestContract contract = new LeaveRequestContract(evaluator);

        User user = new User();
        user.setId(1L);

        ActionEvaluationResult result = contract.evaluatePrerequisites(user, Map.of(
                "dateRanges", List.of(
                        Map.of("startDate", mon.toString(), "endDate", tue.toString()),
                        Map.of("startDate", fri.toString(), "endDate", fri.toString())
                ),
                "reason", "Về quê"
        ));

        assertTrue(result.valid());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> segments = (List<Map<String, Object>>) result.enrichedSlots().get("effectiveSegments");
        assertEquals(2L, ((Number) segments.get(0).get("paidAnnualDays")).longValue());
        assertEquals(0L, ((Number) segments.get(0).get("unpaidDays")).longValue());
        assertEquals(false, segments.get(0).get("acceptUnpaidExcess"));
        assertEquals(0L, ((Number) segments.get(1).get("paidAnnualDays")).longValue());
        assertEquals(1L, ((Number) segments.get(1).get("unpaidDays")).longValue());
        assertEquals(true, segments.get(1).get("acceptUnpaidExcess"));
    }

    @Test
    void overlappingSegmentIsHardRejected() {
        LocalDate mon = LocalDate.of(2026, 11, 30);
        LocalDate tue = LocalDate.of(2026, 12, 1);

        UserShiftScheduleRepository scheduleRepo = mock(UserShiftScheduleRepository.class);
        when(scheduleRepo.findByUserIdAndScheduleDateBetween(eq(1L), any(Date.class), any(Date.class))).thenReturn(List.of());
        CalendarExceptionRepository holidayRepo = mock(CalendarExceptionRepository.class);
        when(holidayRepo.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(List.of());
        WorkingDayService workingDayService = mock(WorkingDayService.class);
        when(workingDayService.isWorkingDay(any(LocalDate.class))).thenReturn(true);
        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        when(annualLeaveService.balance(1L, 2026))
                .thenReturn(new AnnualLeaveService.Balance(2026, 0, 12, 0, 0, 0, 12));
        EmployeeRequestRepository leaveRepo = mock(EmployeeRequestRepository.class);
        when(leaveRepo.countOverlappingRequests(eq(1L), anyCollection(), any(Date.class), any(Date.class))).thenReturn(1L);

        AtomicScheduleSegmenter segmenter = new AtomicScheduleSegmenter(scheduleRepo, holidayRepo, workingDayService);
        ActionDependencyEvaluator evaluator = new ActionDependencyEvaluator(scheduleRepo, annualLeaveService, leaveRepo, segmenter);
        LeaveRequestContract contract = new LeaveRequestContract(evaluator);

        User user = new User();
        user.setId(1L);

        ActionEvaluationResult result = contract.evaluatePrerequisites(user, Map.of(
                "startDate", mon.toString(),
                "endDate", tue.toString(),
                "reason", "Nghỉ phép"
        ));

        assertFalse(result.valid());
        assertTrue(result.advisoryFactText().contains("Trùng đơn hiện có"));
    }

    @Test
    void syncingHolidayAfterLeaveSubmittedAutomaticallyRefundsAnnualLeaveDays() {
        LocalDate thu = LocalDate.of(2026, 12, 3);
        CalendarExceptionRepository holidayRepo = mock(CalendarExceptionRepository.class);
        when(holidayRepo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        EmployeeRequest req = new EmployeeRequest();
        req.setId(500L);
        LeaveRequestDay day = new LeaveRequestDay();
        day.setId(900L);
        day.setLeaveRequest(req);
        day.setLeaveDate(thu);
        day.setLeaveYear(2026);
        day.setPayType("PAID_ANNUAL");
        day.setCountsAgainstPeriod(true);

        LeaveRequestDayRepository dayRepo = mock(LeaveRequestDayRepository.class);
        when(dayRepo.findActiveDaysBetween(thu, thu)).thenReturn(List.of(day));

        PublicHolidayService holidayService = new PublicHolidayService(holidayRepo);
        ReflectionTestUtils.setField(holidayService, "leaveRequestDayRepository", dayRepo);

        Policy holidayPolicy = Policy.builder()
                .id(77L)
                .title("Thông báo nghỉ lễ đột xuất")
                .content("Toàn công ty được nghỉ lễ hưởng nguyên lương vào ngày 03/12/2026.")
                .isActive(true)
                .build();

        List<CalendarException> synced = holidayService.syncFromPolicy(holidayPolicy);
        assertEquals(1, synced.size());
        assertEquals(false, day.getCountsAgainstPeriod());
        assertEquals("HOLIDAY_EXEMPT", day.getPayType());
        verify(dayRepo, times(1)).saveAll(List.of(day));
    }
}
