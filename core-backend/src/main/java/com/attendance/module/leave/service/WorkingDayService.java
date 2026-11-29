package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.module.leave.model.PublicHoliday;
import com.attendance.module.leave.model.WorkingDayOverride;
import com.attendance.module.leave.repository.PublicHolidayRepository;
import com.attendance.module.leave.repository.WorkingDayOverrideRepository;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class WorkingDayService {

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern EXPLICIT_DATE_PATTERN = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\b");
    private static final Pattern MONTH_MENTION_PATTERN = Pattern.compile("\\bthang\\s*(\\d{1,2})(?:\\s*[/\\-]\\s*(\\d{4})|\\s*nam\\s*(\\d{4}))?\\b");
    private static final Pattern WEEK_LIST_PATTERN = Pattern.compile("\\btuan\\s*((?:[1-5](?:\\s*(?:,|va|&|-)\\s*)?)+)");

    private final List<DayOfWeek> workingDays;

    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Autowired(required = false)
    private PublicHolidayRepository publicHolidayRepository;

    @Autowired(required = false)
    private WorkingDayOverrideRepository workingDayOverrideRepository;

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
        this.policyRepository = policyRepository;
    }

    public WorkingDayService(String workingDaysProp, PolicyRepository policyRepository, PublicHolidayRepository publicHolidayRepository) {
        this(workingDaysProp);
        this.policyRepository = policyRepository;
        this.publicHolidayRepository = publicHolidayRepository;
    }

    /**
     * Xác định một ngày có phải là ngày làm việc tiêu chuẩn hay không:
     * 1. Ưu tiên bảng có cấu trúc {@code working_day_overrides} (do HR review & đồng bộ từ thông báo làm bù / Thứ 7).
     * 2. Mặc định Thứ 2 -> Thứ 6 (1..5). Thứ 7 và Chủ Nhật mặc định là ngày nghỉ hàng tuần.
     * 3. Fallback tương thích ngược cho Thứ 7 nếu có thông báo cũ chưa chuyển sang {@code working_day_overrides}.
     */
    public boolean isWorkingDay(LocalDate date) {
        if (date == null) {
            return false;
        }
        if (workingDayOverrideRepository != null) {
            List<WorkingDayOverride> overrides = workingDayOverrideRepository.findByWorkDate(date);
            if (overrides != null && !overrides.isEmpty()) {
                return Boolean.TRUE.equals(overrides.get(overrides.size() - 1).getIsWorkingDay());
            }
        }
        if (workingDays.contains(date.getDayOfWeek())) {
            return true;
        }
        if (date.getDayOfWeek() == DayOfWeek.SATURDAY) {
            return isScheduledWorkingSaturdayByPolicy(date);
        }
        return false;
    }

    /**
     * Kiểm tra một ngày có nằm trong kỳ nghỉ Lễ / Tết đang ACTIVE của bảng {@code public_holidays} hay không
     * (hỗ trợ cả ngày lễ cố định theo năm lẫn ngày lễ lặp hàng năm {@code isRecurringYearly = true}).
     */
    public Optional<PublicHoliday> findActiveHoliday(LocalDate date) {
        if (date == null || publicHolidayRepository == null) {
            return Optional.empty();
        }
        List<PublicHoliday> all = publicHolidayRepository.findAllByOrderByStartDateAsc();
        if (all == null || all.isEmpty()) {
            return Optional.empty();
        }
        for (PublicHoliday h : all) {
            if (matchesActiveHoliday(date, h)) {
                return Optional.of(h);
            }
        }
        return Optional.empty();
    }

    public List<PublicHoliday> findActiveHolidaysInMonth(int month, int year) {
        if (publicHolidayRepository == null) {
            return List.of();
        }
        List<PublicHoliday> all = publicHolidayRepository.findAllByOrderByStartDateAsc();
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        YearMonth ym = YearMonth.of(year, month);
        List<PublicHoliday> matched = new ArrayList<>();
        for (PublicHoliday h : all) {
            if (h == null || h.getStatus() != AccountStatus.ACTIVE) continue;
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

    public Optional<WorkingDayOverride> findWorkingDayOverride(LocalDate date) {
        if (date == null || workingDayOverrideRepository == null) {
            return Optional.empty();
        }
        List<WorkingDayOverride> overrides = workingDayOverrideRepository.findByWorkDate(date);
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

        Optional<PublicHoliday> holidayOpt = findActiveHoliday(date);
        Optional<WorkingDayOverride> overrideOpt = findWorkingDayOverride(date);
        boolean isSwapOff = overrideOpt.isPresent() && Boolean.FALSE.equals(overrideOpt.get().getIsWorkingDay());
        boolean isMakeupWorkday = (overrideOpt.isPresent() && Boolean.TRUE.equals(overrideOpt.get().getIsWorkingDay()))
                || (date.getDayOfWeek() == DayOfWeek.SATURDAY && isScheduledWorkingSaturdayByPolicy(date));
        String makeupNote = overrideOpt.map(WorkingDayOverride::getReason).orElse(null);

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
            baseLabel = isMakeupWorkday ? "Ngày đi làm bù (áp dụng ca mặc định)" : "Ngày làm việc (áp dụng ca mặc định)";
            baseDetail = baseShiftSummary != null && !baseShiftSummary.isBlank()
                    ? (isMakeupWorkday ? "Đi làm bù — " + baseShiftSummary : baseShiftSummary + " (ca mặc định từ DB)")
                    : baseLabel;
        } else {
            baseStatus = UserDayStatus.WEEKLY_REST;
            baseLabel = "Ngày nghỉ hàng tuần";
            baseDetail = baseLabel;
        }

        // Xây dựng ngăn xếp đầy đủ các tầng từ cao -> gốc (tầng đầu tiên là tầng đang có hiệu lực)
        List<DayLayer> layers = new ArrayList<>();
        if (holidayOpt.isPresent()) {
            String hDetail = "Nghỉ lễ hưởng nguyên lương" + (holidayOpt.get().getHolidayName() != null ? " (" + holidayOpt.get().getHolidayName() + ")" : "");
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
                    "Nghỉ lễ hưởng nguyên lương", holidayOpt.get().getHolidayName(), layers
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
     * Đếm số ngày công chuẩn thực tế trong một tháng (đã cộng Thứ 7 theo thông báo và trừ ngày Lễ hưởng lương).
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

    private static boolean matchesActiveHoliday(LocalDate date, PublicHoliday holiday) {
        if (date == null || holiday == null || holiday.getStatus() != AccountStatus.ACTIVE
                || holiday.getStartDate() == null || holiday.getEndDate() == null) {
            return false;
        }
        if (Boolean.TRUE.equals(holiday.getIsRecurringYearly())) {
            MonthDay day = MonthDay.from(date);
            MonthDay start = MonthDay.from(holiday.getStartDate());
            MonthDay end = MonthDay.from(holiday.getEndDate());
            return start.compareTo(end) <= 0
                    ? day.compareTo(start) >= 0 && day.compareTo(end) <= 0
                    : day.compareTo(start) >= 0 || day.compareTo(end) <= 0;
        }
        return !date.isBefore(holiday.getStartDate()) && !date.isAfter(holiday.getEndDate());
    }

    private boolean isScheduledWorkingSaturdayByPolicy(LocalDate saturday) {
        if (policyRepository == null) {
            return false;
        }
        List<Policy> policies = policyRepository.findAll();
        if (policies == null || policies.isEmpty()) {
            return false;
        }
        for (Policy p : policies) {
            if (p == null || !Boolean.TRUE.equals(p.getIsActive())) {
                continue;
            }
            if (p.getEffectiveFrom() != null && p.getEffectiveFrom().isAfter(saturday)) {
                continue;
            }
            if (p.getEffectiveTo() != null && p.getEffectiveTo().isBefore(saturday)) {
                continue;
            }
            if (policyDesignatesWorkingSaturday(p, saturday)) {
                return true;
            }
        }
        return false;
    }

    static boolean policyDesignatesWorkingSaturday(Policy policy, LocalDate saturday) {
        if (policy == null || saturday == null || saturday.getDayOfWeek() != DayOfWeek.SATURDAY) {
            return false;
        }
        String raw = ((policy.getTitle() != null ? policy.getTitle() : "") + "\n"
                + (policy.getContent() != null ? policy.getContent() : "")).trim();
        if (raw.isEmpty()) {
            return false;
        }
        String folded = fold(raw);

        boolean mentionsSaturday = folded.contains("thu 7")
                || folded.contains("thu bay")
                || folded.matches("(?s).*\\bt7\\b.*");
        if (!mentionsSaturday) {
            return false;
        }
        boolean mentionsWorking = folded.contains("lam viec")
                || folded.contains("di lam")
                || folded.contains("lich lam")
                || folded.contains("lam vao");
        boolean negatesSaturday = folded.contains("nghi thu 7")
                || folded.contains("nghi thu bay")
                || folded.contains("khong lam thu 7")
                || folded.contains("khong lam viec thu 7");
        if (!mentionsWorking || negatesSaturday) {
            return false;
        }

        // 1. Khớp đích danh ngày dd/MM hoặc dd/MM/yyyy trong nội dung thông báo (vd: 05/12/2026, 19/12)
        Matcher dm = EXPLICIT_DATE_PATTERN.matcher(raw);
        boolean foundAnyExplicitDate = false;
        while (dm.find()) {
            try {
                int day = Integer.parseInt(dm.group(1));
                int month = Integer.parseInt(dm.group(2));
                int year = dm.group(3) != null ? Integer.parseInt(dm.group(3)) : saturday.getYear();
                if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
                    foundAnyExplicitDate = true;
                    if (day == saturday.getDayOfMonth()
                            && month == saturday.getMonthValue()
                            && year == saturday.getYear()) {
                        return true;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (foundAnyExplicitDate) {
            // Thông báo đã liệt kê danh sách ngày cụ thể mà không chứa ngày Thứ 7 này -> không áp dụng
            return false;
        }

        // 2. Kiểm tra phạm vi tháng áp dụng (nếu thông báo nêu rõ "tháng M" hoặc có effectiveTo trong cùng tháng)
        boolean monthMatched = matchesTargetMonthScope(policy, folded, saturday);
        if (!monthMatched) {
            return false;
        }

        // 3. Khớp theo thứ tự tuần trong tháng (vd: "thứ 7 tuần 1, 3" hoặc "tuần 2 và 4")
        int saturdayIndexInMonth = ((saturday.getDayOfMonth() - 1) / 7) + 1;
        Matcher wm = WEEK_LIST_PATTERN.matcher(folded);
        Set<Integer> allowedWeeks = new LinkedHashSet<>();
        while (wm.find()) {
            Matcher digitMatcher = Pattern.compile("[1-5]").matcher(wm.group(1));
            while (digitMatcher.find()) {
                allowedWeeks.add(Integer.parseInt(digitMatcher.group()));
            }
        }
        if (!allowedWeeks.isEmpty()) {
            return allowedWeeks.contains(saturdayIndexInMonth);
        }

        // 4. Thông báo nêu áp dụng cho toàn bộ các ngày Thứ 7 trong tháng đó (vd: "tất cả các thứ 7 tháng 12")
        return folded.contains("tat ca") || folded.contains("cac ngay thu 7") || folded.contains("cac buoi thu 7");
    }

    private static boolean matchesTargetMonthScope(Policy policy, String folded, LocalDate saturday) {
        Matcher mm = MONTH_MENTION_PATTERN.matcher(folded);
        boolean mentionsAnyMonth = false;
        while (mm.find()) {
            mentionsAnyMonth = true;
            try {
                int m = Integer.parseInt(mm.group(1));
                String yStr = mm.group(2) != null ? mm.group(2) : mm.group(3);
                int y = yStr != null ? Integer.parseInt(yStr) : saturday.getYear();
                if (m == saturday.getMonthValue() && y == saturday.getYear()) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        if (mentionsAnyMonth) {
            return false;
        }
        // Nếu không ghi "tháng X" trong nội dung, chỉ áp dụng khi thông báo có khung hiệu lực đóng trong tháng đó
        return policy.getEffectiveFrom() != null && policy.getEffectiveTo() != null
                && !policy.getEffectiveFrom().isAfter(saturday)
                && !policy.getEffectiveTo().isBefore(saturday);
    }

    private static String fold(String input) {
        String normalized = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return DIACRITICS.matcher(normalized)
                .replaceAll("")
                .replace('đ', 'd')
                .replace('Đ', 'd');
    }
}
