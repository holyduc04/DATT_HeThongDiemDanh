package com.attendance.module.chatbot.engine.action;

import com.attendance.enums.AccountStatus;
import com.attendance.module.leave.model.PublicHoliday;
import com.attendance.module.leave.repository.PublicHolidayRepository;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Động cơ phân đoạn nguyên tử và phát hiện "đục lỗ" lịch ca.
 * Đảm bảo đồng bộ tuyệt đối với logic phân bổ ngày của AnnualLeaveService (lines 273-318).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AtomicScheduleSegmenter {

    @Autowired(required = false)
    private final UserShiftScheduleRepository scheduleRepository;

    @Autowired(required = false)
    private final PublicHolidayRepository holidayRepository;

    @Autowired(required = false)
    private final WorkingDayService workingDayService;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public SlicingResult slice(Long userId, LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return SlicingResult.builder()
                    .totalCalendarDays(0)
                    .actualDeductibleDays(0)
                    .slices(Collections.emptyList())
                    .exemptDates(Collections.emptyList())
                    .build();
        }

        // 1. Lấy danh sách phân ca thực tế của nhân viên trong khoảng ngày
        Map<LocalDate, List<UserShiftSchedule>> schedulesByDate = new HashMap<>();
        boolean hasAssignedRoster = false;
        if (userId != null && scheduleRepository != null) {
            try {
                List<UserShiftSchedule> schedules = scheduleRepository.findByUserIdAndScheduleDateBetween(
                        userId, Date.valueOf(startDate), Date.valueOf(endDate));
                for (UserShiftSchedule s : schedules) {
                    if (s.getScheduleDate() != null) {
                        schedulesByDate.computeIfAbsent(s.getScheduleDate().toLocalDate(), k -> new ArrayList<>()).add(s);
                    }
                }
                hasAssignedRoster = !schedulesByDate.isEmpty();
            } catch (Exception e) {
                log.warn("Lỗi khi đọc ca làm việc của user {}: {}", userId, e.getMessage());
            }
        }

        // 2. Lấy danh sách ngày nghỉ lễ
        List<PublicHoliday> holidays = Collections.emptyList();
        if (holidayRepository != null) {
            try {
                holidays = holidayRepository.findAllByOrderByStartDateAsc();
            } catch (Exception e) {
                log.warn("Lỗi khi đọc danh sách ngày lễ: {}", e.getMessage());
            }
        }

        List<AtomicDaySlice> slices = new ArrayList<>();
        List<LocalDate> exemptDates = new ArrayList<>();
        List<String> exemptExplanations = new ArrayList<>();
        int deductibleDays = 0;
        int totalCalendar = 0;

        LocalDate cur = startDate;
        while (!cur.isAfter(endDate)) {
            totalCalendar++;

            // Kiểm tra ngày lễ
            PublicHoliday holiday = findMatchingHoliday(cur, holidays);
            if (holiday != null) {
                exemptDates.add(cur);
                slices.add(AtomicDaySlice.builder()
                        .date(cur)
                        .type(AtomicDaySlice.SliceType.EXEMPT_HOLIDAY)
                        .reason("Nghỉ lễ: " + holiday.getHolidayName())
                        .build());
                exemptExplanations.add(cur.format(DATE_FMT) + ": Nghỉ lễ (" + holiday.getHolidayName() + ")");
                cur = cur.plusDays(1);
                continue;
            }

            // Kiểm tra lịch ca / ngày làm việc
            if (hasAssignedRoster) {
                List<UserShiftSchedule> assigned = schedulesByDate.get(cur);
                if (assigned != null && !assigned.isEmpty()) {
                    // Có ca làm việc được giao
                    UserShiftSchedule primaryShift = assigned.get(0);
                    Long shiftId = primaryShift.getShift() != null ? primaryShift.getShift().getId() : null;
                    String shiftName = primaryShift.getShift() != null ? primaryShift.getShift().getShiftName() : "Ca làm việc";
                    String startTime = primaryShift.getShift() != null && primaryShift.getShift().getStartTime() != null
                            ? primaryShift.getShift().getStartTime().toString() : null;
                    String endTime = primaryShift.getShift() != null && primaryShift.getShift().getEndTime() != null
                            ? primaryShift.getShift().getEndTime().toString() : null;
                    boolean isOvernight = primaryShift.getShift() != null && Boolean.TRUE.equals(primaryShift.getShift().getIsOvernight());

                    deductibleDays++;
                    slices.add(AtomicDaySlice.builder()
                            .date(cur)
                            .shiftId(shiftId)
                            .shiftName(shiftName)
                            .startTime(startTime)
                            .endTime(endTime)
                            .isOvernight(isOvernight)
                            .type(AtomicDaySlice.SliceType.WORKING_DAY)
                            .reason("Có ca làm việc phân bổ (" + shiftName + ")")
                            .build());
                } else {
                    // Đục lỗ: Nhân viên KHÔNG có ca làm việc trong ngày này (ngày nghỉ ca xoay tua)
                    exemptDates.add(cur);
                    slices.add(AtomicDaySlice.builder()
                            .date(cur)
                            .type(AtomicDaySlice.SliceType.EXEMPT_NO_SHIFT)
                            .reason("Ngày nghỉ ca (không có lịch làm việc)")
                            .build());
                    exemptExplanations.add(cur.format(DATE_FMT) + ": Nghỉ ca xoay vòng (không có lịch làm)");
                }
            } else {
                // Chưa có lịch ca phân bổ (tháng xa) -> dựa theo WorkingDayService mặc định
                boolean isWork = workingDayService != null ? workingDayService.isWorkingDay(cur)
                        : (cur.getDayOfWeek().getValue() >= 1 && cur.getDayOfWeek().getValue() <= 5);

                if (isWork) {
                    deductibleDays++;
                    slices.add(AtomicDaySlice.builder()
                            .date(cur)
                            .type(AtomicDaySlice.SliceType.WORKING_DAY)
                            .reason("Ngày làm việc theo tuần tiêu chuẩn")
                            .build());
                } else {
                    exemptDates.add(cur);
                    slices.add(AtomicDaySlice.builder()
                            .date(cur)
                            .type(AtomicDaySlice.SliceType.EXEMPT_NO_SHIFT)
                            .reason("Ngày nghỉ cuối tuần theo lịch tuần tiêu chuẩn")
                            .build());
                    exemptExplanations.add(cur.format(DATE_FMT) + ": Nghỉ cuối tuần");
                }
            }

            cur = cur.plusDays(1);
        }

        String fullExemptExplanation = exemptExplanations.isEmpty() ? null
                : String.join("; ", exemptExplanations);

        return SlicingResult.builder()
                .totalCalendarDays(totalCalendar)
                .actualDeductibleDays(deductibleDays)
                .slices(slices)
                .exemptDates(exemptDates)
                .exemptExplanation(fullExemptExplanation)
                .build();
    }

    private PublicHoliday findMatchingHoliday(LocalDate date, List<PublicHoliday> holidays) {
        if (holidays == null || holidays.isEmpty()) return null;
        for (PublicHoliday holiday : holidays) {
            if (holiday.getStatus() != AccountStatus.ACTIVE) continue;
            if (Boolean.TRUE.equals(holiday.getIsRecurringYearly())) {
                MonthDay day = MonthDay.from(date);
                MonthDay start = MonthDay.from(holiday.getStartDate());
                MonthDay end = MonthDay.from(holiday.getEndDate());
                boolean matches = start.compareTo(end) <= 0
                        ? day.compareTo(start) >= 0 && day.compareTo(end) <= 0
                        : day.compareTo(start) >= 0 || day.compareTo(end) <= 0;
                if (matches) return holiday;
            } else {
                if (holiday.getStartDate() != null && holiday.getEndDate() != null) {
                    if (!date.isBefore(holiday.getStartDate()) && !date.isAfter(holiday.getEndDate())) {
                        return holiday;
                    }
                }
            }
        }
        return null;
    }
}
