package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.system.repository.PolicyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class WorkingDayService {

    private final List<DayOfWeek> workingDays;

    @Autowired(required = false)
    private CalendarExceptionRepository calendarExceptionRepository;

    private static final List<CalendarExceptionDayType> OVERRIDE_TYPES = List.of(
            CalendarExceptionDayType.COMPENSATORY_WORKDAY,
            CalendarExceptionDayType.COMPENSATORY_OFF
    );

    @Autowired
    public WorkingDayService(@Value("${attendance.working-days:1,2,3,4,5}") String workingDaysProp) {
        this.workingDays = Arrays.stream(workingDaysProp.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Integer::parseInt)
                .map(DayOfWeek::of)
                .collect(Collectors.toList());
    }

    public WorkingDayService(String workingDaysProp, PolicyRepository policyRepository) {
        this(workingDaysProp);
    }

    public WorkingDayService(String workingDaysProp, PolicyRepository policyRepository, CalendarExceptionRepository calendarExceptionRepository) {
        this(workingDaysProp);
        this.calendarExceptionRepository = calendarExceptionRepository;
    }

    /**
     * Xác định một ngày có phải là ngày làm việc tiêu chuẩn hay không:
     * 1. Ưu tiên bản ghi điều chỉnh có cấu trúc trong {@code calendar_exceptions} ({@code COMPENSATORY_WORKDAY}/{@code COMPENSATORY_OFF}) cho mọi ngày trong tuần (kể cả Thứ 7, Chủ Nhật).
     * 2. Sau đó kiểm tra danh sách ngày làm việc chuẩn cấu hình ({@code attendance.working-days}, mặc định Thứ 2 -> Thứ 6).
     */
    public boolean isWorkingDay(LocalDate date) {
        if (date == null) {
            return false;
        }
        if (calendarExceptionRepository != null) {
            List<CalendarException> overrides = calendarExceptionRepository.findActiveOverridesOnDate(OVERRIDE_TYPES, date);
            if (overrides != null && !overrides.isEmpty()) {
                return overrides.get(overrides.size() - 1).isCompensatoryWorkday();
            }
        }
        return workingDays.contains(date.getDayOfWeek());
    }

    /**
     * Phiên bản không phát sinh SQL từ danh sách {@code calendar_exceptions} đã nạp sẵn theo lô.
     * Chỉ áp dụng các ngoại lệ phạm vi toàn công ty ({@code branchId/departmentId/shiftId == null})
     * để không làm rò rỉ ngoại lệ của chi nhánh/phòng ban khác; trả {@link Optional} để tương thích Mockito mock.
     */
    public Optional<Boolean> isWorkingDayFromPreloaded(LocalDate date, Collection<CalendarException> preloadedExceptions) {
        if (date == null) {
            return Optional.of(Boolean.FALSE);
        }
        if (preloadedExceptions != null && !preloadedExceptions.isEmpty()) {
            CalendarException lastMatch = null;
            for (CalendarException c : preloadedExceptions) {
                if (c == null || c.getStatus() != AccountStatus.ACTIVE || c.getDayType() == null) continue;
                if (!OVERRIDE_TYPES.contains(c.getDayType())) continue;
                if (c.getBranchId() != null || c.getDepartmentId() != null || c.getShiftId() != null) continue;
                if (c.getStartDate() == null || c.getEndDate() == null) continue;
                if (date.isBefore(c.getStartDate()) || date.isAfter(c.getEndDate())) continue;
                if (lastMatch == null
                        || (c.getId() != null && (lastMatch.getId() == null || c.getId() >= lastMatch.getId()))
                        || (c.getId() == null && lastMatch.getId() == null)) {
                    lastMatch = c;
                }
            }
            if (lastMatch != null) {
                return Optional.of(Boolean.valueOf(lastMatch.isCompensatoryWorkday()));
            }
        }
        return Optional.of(Boolean.valueOf(workingDays.contains(date.getDayOfWeek())));
    }

    /**
     * Kiểm tra một ngày có nằm trong kỳ nghỉ Lễ / Tết ({@code PUBLIC_HOLIDAY}) đang ACTIVE của bảng {@code calendar_exceptions} hay không
     * (hỗ trợ cả ngày lễ cố định theo năm lẫn ngày lễ lặp hàng năm {@code isRecurringYearly = true}).
     */
    public Optional<CalendarException> findActiveHoliday(LocalDate date) {
        if (date == null || calendarExceptionRepository == null) {
            return Optional.empty();
        }
        List<CalendarException> all = calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY);
        if (all == null || all.isEmpty()) {
            return Optional.empty();
        }
        for (CalendarException h : all) {
            if (matchesActiveHoliday(date, h)) {
                return Optional.of(h);
            }
        }
        return Optional.empty();
    }

    public List<CalendarException> findActiveHolidaysInMonth(int month, int year) {
        if (calendarExceptionRepository == null) {
            return List.of();
        }
        List<CalendarException> all = calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY);
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        YearMonth ym = YearMonth.of(year, month);
        List<CalendarException> matched = new ArrayList<>();
        for (CalendarException h : all) {
            if (h == null || !h.isPublicHoliday() || h.getStatus() != AccountStatus.ACTIVE) continue;
            for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
                if (matchesActiveHoliday(d, h)) {
                    matched.add(h);
                    break;
                }
            }
        }
        return matched;
    }

    public enum UserDayStatus {
        PUBLIC_HOLIDAY,
        SWAP_OFF,
        APPROVED_LEAVE,
        ASSIGNED_WORKDAY,
        ROTATING_SHIFT_OFF,
        UNSCHEDULED_WORKDAY,
        WEEKLY_REST
    }

    public record DayLayer(
            int priority,
            String layer,
            boolean effective,
            String detail
    ) {}

    public record UserDayClassification(
            UserDayStatus status,
            boolean isDayOff,
            boolean isPublicHoliday,
            boolean isMakeupWorkday,
            String label,
            String note,
            List<DayLayer> layers
    ) {
        public UserDayClassification(
                UserDayStatus status,
                boolean isDayOff,
                boolean isPublicHoliday,
                boolean isMakeupWorkday,
                String label,
                String note) {
            this(status, isDayOff, isPublicHoliday, isMakeupWorkday, label, note, List.of());
        }
    }

    public Optional<CalendarException> findWorkingDayOverride(LocalDate date) {
        if (date == null || calendarExceptionRepository == null) {
            return Optional.empty();
        }
        List<CalendarException> overrides = calendarExceptionRepository.findActiveOverridesOnDate(OVERRIDE_TYPES, date);
        if (overrides == null || overrides.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(overrides.get(overrides.size() - 1));
    }

    public UserDayClassification classifyUserDay(
            LocalDate date,
            boolean hasShiftOnDate,
            boolean hasRosterInPeriod,
            boolean hasApprovedLeaveOnDate) {
        return classifyUserDay(date, hasShiftOnDate, hasRosterInPeriod, hasApprovedLeaveOnDate, null);
    }

    /**
     * Phân loại trạng thái ngày làm việc cho từng nhân viên theo thứ tự ưu tiên 4 tầng (Overlay)
     * và trả kèm đầy đủ {@code layers} (từ tầng cao nhất xuống tầng gốc) để hỗ trợ suy luận bóc tầng.
     */
    public UserDayClassification classifyUserDay(
            LocalDate date,
            boolean hasShiftOnDate,
            boolean hasRosterInPeriod,
            boolean hasApprovedLeaveOnDate,
            String baseShiftSummary) {
        if (date == null) {
            return new UserDayClassification(UserDayStatus.WEEKLY_REST, true, false, false, "Chưa xác định", null, List.of());
        }

        Optional<CalendarException> holidayOpt = findActiveHoliday(date);
        Optional<CalendarException> overrideOpt = findWorkingDayOverride(date);
        boolean isSwapOff = overrideOpt.isPresent() && overrideOpt.get().isCompensatoryOff();
        boolean isMakeupWorkday = overrideOpt.isPresent() && overrideOpt.get().isCompensatoryWorkday();
        String makeupNote = overrideOpt.map(CalendarException::getTitle).orElse(null);

        // Xác định tầng gốc (Tầng 4 — lịch làm việc/ca gốc nếu không bị tầng trên ghi đè)
        UserDayStatus baseStatus;
        String baseLabel;
        String baseDetail;
        if (hasShiftOnDate) {
            baseStatus = UserDayStatus.ASSIGNED_WORKDAY;
            baseLabel = isMakeupWorkday ? "Ngày đi làm bù (đã có ca phân công)" : "Ngày làm việc có ca phân công";
            baseDetail = baseShiftSummary != null && !baseShiftSummary.isBlank() ? baseShiftSummary : baseLabel;
        } else if (hasRosterInPeriod) {
            baseStatus = UserDayStatus.ROTATING_SHIFT_OFF;
            baseLabel = "Ngày nghỉ theo lịch phân ca";
            baseDetail = isMakeupWorkday
                    ? "Công ty có lịch làm bù ngày này, nhưng lịch phân ca của bạn hiện không có ca"
                    : baseLabel;
        } else if (isMakeupWorkday || workingDays.contains(date.getDayOfWeek())) {
            baseStatus = UserDayStatus.UNSCHEDULED_WORKDAY;
            baseLabel = isMakeupWorkday ? "Ngày đi làm bù (chưa được phân ca)" : "Ngày làm việc (chưa được phân ca)";
            baseDetail = baseShiftSummary != null && !baseShiftSummary.isBlank()
                    ? (isMakeupWorkday ? "Đi làm bù — " + baseShiftSummary : baseShiftSummary)
                    : baseLabel;
        } else {
            baseStatus = UserDayStatus.WEEKLY_REST;
            baseLabel = "Ngày nghỉ hàng tuần";
            baseDetail = baseLabel;
        }

        // Xây dựng ngăn xếp đầy đủ các tầng từ cao -> gốc (tầng đầu tiên là tầng đang có hiệu lực)
        List<DayLayer> layers = new ArrayList<>();
        if (holidayOpt.isPresent()) {
            String hDetail = "Nghỉ lễ hưởng nguyên lương" + (holidayOpt.get().getTitle() != null ? " (" + holidayOpt.get().getTitle() + ")" : "");
            layers.add(new DayLayer(1, UserDayStatus.PUBLIC_HOLIDAY.name(), layers.isEmpty(), hDetail));
        }
        if (isSwapOff) {
            String sDetail = "Nghỉ hoán đổi theo thông báo" + (makeupNote != null && !makeupNote.isBlank() ? " (" + makeupNote + ")" : "");
            layers.add(new DayLayer(2, UserDayStatus.SWAP_OFF.name(), layers.isEmpty(), sDetail));
        }
        if (hasApprovedLeaveOnDate) {
            layers.add(new DayLayer(3, UserDayStatus.APPROVED_LEAVE.name(), layers.isEmpty(), "Đơn nghỉ phép đã được duyệt"));
        }
        layers.add(new DayLayer(4, baseStatus.name(), layers.isEmpty(), baseDetail));

        // Tầng thắng cuộc (tầng cao nhất)
        if (holidayOpt.isPresent()) {
            return new UserDayClassification(
                    UserDayStatus.PUBLIC_HOLIDAY, true, true, false,
                    "Nghỉ lễ hưởng nguyên lương", holidayOpt.get().getTitle(), layers
            );
        }
        if (isSwapOff) {
            return new UserDayClassification(
                    UserDayStatus.SWAP_OFF, true, false, false,
                    "Nghỉ hoán đổi theo thông báo", makeupNote, layers
            );
        }
        if (hasApprovedLeaveOnDate) {
            return new UserDayClassification(
                    UserDayStatus.APPROVED_LEAVE, true, false, isMakeupWorkday,
                    "Nghỉ phép đã được duyệt", null, layers
            );
        }
        if (baseStatus == UserDayStatus.ASSIGNED_WORKDAY) {
            return new UserDayClassification(
                    UserDayStatus.ASSIGNED_WORKDAY, false, false, isMakeupWorkday,
                    baseLabel, makeupNote, layers
            );
        }
        if (baseStatus == UserDayStatus.ROTATING_SHIFT_OFF) {
            String note = isMakeupWorkday
                    ? "Công ty có lịch làm bù ngày này, nhưng lịch phân ca của bạn hiện không có ca"
                    : null;
            return new UserDayClassification(
                    UserDayStatus.ROTATING_SHIFT_OFF, true, false, isMakeupWorkday,
                    baseLabel, note, layers
            );
        }
        if (baseStatus == UserDayStatus.UNSCHEDULED_WORKDAY) {
            return new UserDayClassification(
                    UserDayStatus.UNSCHEDULED_WORKDAY, false, false, isMakeupWorkday,
                    baseLabel, makeupNote, layers
            );
        }
        return new UserDayClassification(
                UserDayStatus.WEEKLY_REST, true, false, false,
                baseLabel, null, layers
        );
    }

    /**
     * Ngày làm việc thực tế phải đi làm (là ngày làm việc theo lịch/thông báo VÀ không phải ngày nghỉ Lễ/Tết).
     */
    public boolean isEffectiveWorkingDay(LocalDate date) {
        return isWorkingDay(date) && findActiveHoliday(date).isEmpty();
    }

    /**
     * Đếm số ngày công chuẩn thực tế trong một tháng (đã cộng ngày làm bù và trừ ngày nghỉ hoán đổi / Lễ hưởng lương).
     */
    public int countWorkingDaysInMonth(int month, int year) {
        YearMonth ym = YearMonth.of(year, month);
        int count = 0;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (isEffectiveWorkingDay(d)) {
                count++;
            }
        }
        return count;
    }

    private static boolean matchesActiveHoliday(LocalDate date, CalendarException holiday) {
        return holiday != null && holiday.isPublicHoliday() && holiday.matchesDate(date);
    }
}
