package com.attendance.module.leave.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.service.strategy.DayOffShiftStrategy;
import com.attendance.module.leave.service.strategy.ShiftDayEvaluationContext;
import com.attendance.module.leave.service.strategy.ShiftDayStrategy;
import com.attendance.module.leave.service.strategy.StopWorkShiftStrategy;
import com.attendance.module.leave.service.strategy.WorkingDayShiftStrategy;
import com.attendance.module.leave.service.workday.ExceptionStackResolver;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tầng nền tảng phân giải quy tắc ngày & khung giờ hiệu lực (EffectiveDayRule) cho từng nhân sự/phạm vi.
 *
 * <p>Kết hợp bảng {@code calendar_exceptions} (có phạm vi chi nhánh/phòng ban/ca, quy tắc giờ hiệu lực,
 * tỷ lệ hưởng lương phần miễn trừ, loại ngày tăng ca và các cờ miễn phạt) với lịch làm việc tiêu chuẩn
 * từ {@link WorkingDayService}.</p>
 */
@Service
public class EffectiveDayRuleService {

    private static final BigDecimal DEFAULT_EXCUSE_PAY_RATE = new BigDecimal("1.00");
    private static final BigDecimal ZERO_PAY_RATE = new BigDecimal("0.00");
    private static final Set<String> VALID_OT_DAY_TYPES = Set.of("WORKDAY", "REST_DAY", "HOLIDAY");
    private static final long MINUTES_PER_DAY = 24L * 60L;
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private final CalendarExceptionRepository calendarExceptionRepository;
    private final WorkingDayService workingDayService;
    private final List<ShiftDayStrategy> shiftDayStrategies;
    private final ExceptionStackResolver exceptionStackResolver = new ExceptionStackResolver();

    @Autowired
    public EffectiveDayRuleService(
            CalendarExceptionRepository calendarExceptionRepository,
            WorkingDayService workingDayService,
            List<ShiftDayStrategy> shiftDayStrategies
    ) {
        this.calendarExceptionRepository = calendarExceptionRepository;
        this.workingDayService = workingDayService;
        this.shiftDayStrategies = (shiftDayStrategies == null || shiftDayStrategies.isEmpty())
                ? defaultStrategies()
                : List.copyOf(shiftDayStrategies);
    }

    public EffectiveDayRuleService(
            CalendarExceptionRepository calendarExceptionRepository,
            WorkingDayService workingDayService
    ) {
        this(calendarExceptionRepository, workingDayService, defaultStrategies());
    }

    private static List<ShiftDayStrategy> defaultStrategies() {
        return List.of(
                new DayOffShiftStrategy(),
                new StopWorkShiftStrategy(),
                new WorkingDayShiftStrategy()
        );
    }

    /**
     * Kết quả phân giải quy tắc hiệu lực cho một ngày cụ thể.
     */
    public record EffectiveDayRule(
            Long exceptionId,
            String title,
            boolean isWorkingDay,
            boolean countsInNominalWorkdays,
            LocalTime effectiveStart,
            LocalTime effectiveEnd,
            long baseMinutes,
            long requiredMinutes,
            long excusedMinutes,
            BigDecimal excusePayRate,
            boolean exemptAnnualLeave,
            String otDayType,
            boolean waiveLate,
            boolean waiveEarlyLeave,
            boolean allowRemoteWithoutGps
    ) {
        /**
         * Chuỗi chữ ký nguồn gốc ổn định để đưa vào hash bản chụp chấm công (V62).
         */
        public String provenanceSignature() {
            return String.join("|",
                    exceptionId == null ? "NONE" : String.valueOf(exceptionId),
                    String.valueOf(isWorkingDay),
                    String.valueOf(countsInNominalWorkdays),
                    effectiveStart == null ? "NONE" : effectiveStart.toString(),
                    effectiveEnd == null ? "NONE" : effectiveEnd.toString(),
                    excusePayRate == null ? "1.00" : excusePayRate.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                    otDayType == null ? "WORKDAY" : otDayType,
                    String.valueOf(waiveLate),
                    String.valueOf(waiveEarlyLeave),
                    String.valueOf(allowRemoteWithoutGps)
            );
        }
    }

    /**
     * Kết quả phân loại ngày thống nhất cho 1 nhân sự tại 1 ngày cụ thể.
     * Nguồn sự thật duy nhất dùng chung cho {@code ScheduleController} (/schedules/my-calendar)
     * và {@code ScheduleQueryTool} (Chatbot query_schedule).
     */
    public record UserDayView(
            String dayStatus,
            boolean isDayOff,
            boolean isPublicHoliday,
            boolean hasExceptionOverride,
            String label,
            String ruleTitle,
            String note,
            EffectiveDayRule rule
    ) {
    }

    /**
     * Phân loại và mô tả đầy đủ 1 ngày làm việc/nghỉ của nhân sự theo đúng quy tắc tổ hợp V121
     * (phạm vi chi nhánh/phòng ban/ca, giờ hiệu lực, tỷ lệ hưởng ngừng việc, miễn GPS/đi muộn/về sớm).
     * Không gán cứng nhãn "Đi làm bù" hay "Nghỉ hoán đổi" cho mọi ngoại lệ.
     */
    public UserDayView describeUserDay(
            User user,
            LocalDate date,
            Shift primaryShift,
            boolean hasShiftOnDate,
            boolean hasRosterInPeriod,
            boolean hasApprovedLeaveOnDate
    ) {
        EffectiveDayRule rule = resolve(user, date, primaryShift);
        boolean hasException = rule.exceptionId() != null;
        boolean isHoliday = "HOLIDAY".equalsIgnoreCase(rule.otDayType()) && !rule.isWorkingDay();
        boolean isStopWork = !rule.isWorkingDay() && rule.countsInNominalWorkdays();
        boolean isAdjustedOff = !rule.isWorkingDay() && !rule.countsInNominalWorkdays() && hasException && !isHoliday;
        boolean isAdjustedWorkday = rule.isWorkingDay() && hasException;

        String ruleTitle = (rule.title() != null && !rule.title().isBlank()) ? rule.title().trim() : null;
        String note = buildDayViewNote(rule, primaryShift, ruleTitle);

        if (isHoliday) {
            return new UserDayView(
                    "PUBLIC_HOLIDAY", true, true, true,
                    "Ngày nghỉ lễ hưởng nguyên lương", ruleTitle, note, rule);
        }
        if (isStopWork) {
            int pct = rule.excusePayRate() != null
                    ? rule.excusePayRate().multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).intValue()
                    : 100;
            String stopLabel = "Ngừng việc hưởng " + pct + "% lương";
            return new UserDayView(
                    "STOP_WORK_EXCUSED", true, false, true,
                    stopLabel, ruleTitle, note, rule);
        }
        if (isAdjustedOff) {
            String offLabel = ruleTitle != null ? ruleTitle : "Ngày nghỉ điều chỉnh";
            return new UserDayView(
                    "SWAP_OFF", true, false, true,
                    offLabel, ruleTitle, note, rule);
        }
        if (hasApprovedLeaveOnDate) {
            return new UserDayView(
                    "APPROVED_LEAVE", true, false, hasException,
                    "Nghỉ phép đã duyệt", ruleTitle, note, rule);
        }
        if (rule.isWorkingDay()) {
            if (hasShiftOnDate) {
                String workLabel = isAdjustedWorkday ? "Ngày làm việc điều chỉnh" : "Ngày làm việc";
                return new UserDayView(
                        "ASSIGNED_WORKDAY", false, false, hasException,
                        workLabel, ruleTitle, note, rule);
            }
            if (hasRosterInPeriod) {
                return new UserDayView(
                        "ROTATING_SHIFT_OFF", true, false, hasException,
                        "Nghỉ theo lịch phân ca", ruleTitle, note, rule);
            }
            String unassignedLabel = isAdjustedWorkday
                    ? "Ngày làm việc điều chỉnh (chưa phân ca)"
                    : "Ngày làm việc (chưa phân ca)";
            return new UserDayView(
                    "ASSIGNED_WORKDAY", false, false, hasException,
                    unassignedLabel, ruleTitle, note, rule);
        }
        return new UserDayView(
                "WEEKLY_REST", true, false, false,
                "Ngày nghỉ cuối tuần", null, null, rule);
    }

    private String buildDayViewNote(EffectiveDayRule rule, Shift primaryShift, String ruleTitle) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (ruleTitle != null) {
            parts.add(ruleTitle);
        }
        boolean hasTimeOverride = primaryShift != null
                && rule.isWorkingDay()
                && rule.effectiveStart() != null
                && rule.effectiveEnd() != null
                && (!rule.effectiveStart().equals(primaryShift.getStartTime())
                || !rule.effectiveEnd().equals(primaryShift.getEndTime()));
        if (hasTimeOverride) {
            parts.add("Giờ hiệu lực: " + rule.effectiveStart().format(TIME_FORMATTER)
                    + " - " + rule.effectiveEnd().format(TIME_FORMATTER));
        }
        if (rule.allowRemoteWithoutGps()) {
            parts.add("Cho phép chấm công không cần GPS");
        }
        if (rule.waiveLate()) {
            parts.add("Miễn phạt đi muộn");
        }
        if (rule.waiveEarlyLeave()) {
            parts.add("Miễn phạt về sớm");
        }
        return parts.isEmpty() ? null : String.join("; ", parts);
    }

    /**
     * Kết quả đánh giá công chuẩn, công hưởng lương và đi muộn/về sớm của 1 ca trong 1 ngày.
     * Nguồn sự thật duy nhất dùng chung cho cả {@code DailyTimesheetSnapshotService} và {@code TimesheetDraftService}.
     */
    public record ShiftEvaluation(
            long standardMinutes,
            long actualMinutes,
            long paidMinutes,
            long unpaidMinutes,
            int lateMinutes,
            int earlyMinutes,
            String outcomeStatus,
            String draftNote
    ) {
    }

    /**
     * Đánh giá thống nhất 1 ca làm việc trong ngày bằng Strategy Pattern ({@link ShiftDayStrategy}).
     */
    public ShiftEvaluation evaluateShift(
            LocalDate date,
            Shift shift,
            EffectiveDayRule rule,
            LocalDateTime checkIn,
            LocalDateTime checkOut,
            boolean absent,
            String leavePayType,
            Boolean leaveIsPaid,
            BigDecimal leaveSalaryRate
    ) {
        ShiftDayEvaluationContext context = new ShiftDayEvaluationContext(
                date, shift, rule, checkIn, checkOut, absent, leavePayType, leaveIsPaid, leaveSalaryRate, this);
        return shiftDayStrategies.stream()
                .filter(strategy -> strategy.supports(rule))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy ShiftDayStrategy phù hợp cho rule: " + rule))
                .evaluate(context);
    }

    public String buildStopWorkNote(EffectiveDayRule rule) {
        if (rule == null) return "Nghỉ ngừng việc";
        int percent = rule.excusePayRate() == null ? 100
                : rule.excusePayRate().multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).intValue();
        String base = "Nghỉ ngừng việc (hưởng " + percent + "%)";
        return (rule.title() != null && !rule.title().isBlank()) ? base + " - " + rule.title() : base;
    }

    public String buildAdjustedWindowNote(EffectiveDayRule rule) {
        String range = (rule.effectiveStart() != null ? rule.effectiveStart().format(TIME_FORMATTER) : "..")
                + "-" + (rule.effectiveEnd() != null ? rule.effectiveEnd().format(TIME_FORMATTER) : "..");
        return "Điều chỉnh khung giờ (" + range + ")";
    }

    /**
     * Phân giải quy tắc ngày hiệu lực cho một nhân viên cụ thể và ca làm việc tương ứng.
     */
    public EffectiveDayRule resolve(User user, LocalDate date, Shift shift) {
        Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
        Long departmentId = user != null ? user.getDepartmentId() : null;
        return resolve(branchId, departmentId, date, shift);
    }

    /**
     * Nạp lô 1 lần duy nhất bảng {@code calendar_exceptions} cho cả kỳ bảng công/nháp để loại bỏ
     * hàng nghìn truy vấn N+1 trong vòng lặp ngày × nhân viên.
     */
    public PeriodRuleResolver preloadResolver() {
        List<CalendarException> allExceptions = loadAllExceptions();
        return new PeriodRuleResolver(allExceptions);
    }

    public final class PeriodRuleResolver {
        private final List<CalendarException> allExceptions;
        private final Map<String, EffectiveDayRule> ruleCache = new HashMap<>();
        private final Map<LocalDate, Boolean> workingDayCache = new HashMap<>();
        private final Map<String, Integer> nominalWorkdaysCache = new HashMap<>();

        private PeriodRuleResolver(List<CalendarException> allExceptions) {
            this.allExceptions = allExceptions == null ? List.of() : List.copyOf(allExceptions);
        }

        public List<CalendarException> allExceptions() {
            return allExceptions;
        }

        public EffectiveDayRule resolve(User user, LocalDate date, Shift shift) {
            Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
            Long departmentId = user != null ? user.getDepartmentId() : null;
            return resolve(branchId, departmentId, date, shift);
        }

        public EffectiveDayRule resolve(Long branchId, Long departmentId, LocalDate date, Shift shift) {
            Long shiftId = shift != null ? shift.getId() : null;
            // Chỉ cache khi shift là null hoặc có shiftId + giờ cố định trong cùng kỳ
            if (shift != null && shiftId == null) {
                return resolveWithExceptions(branchId, departmentId, date, shift, allExceptions, workingDayCache);
            }
            String key = (branchId == null ? "-" : branchId) + "|"
                    + (departmentId == null ? "-" : departmentId) + "|"
                    + date + "|"
                    + (shiftId == null ? "-" : shiftId);
            return ruleCache.computeIfAbsent(key,
                    ignored -> resolveWithExceptions(branchId, departmentId, date, shift, allExceptions, workingDayCache));
        }

        public EffectiveDayRule resolveForSchedule(User user, LocalDate date, UserShiftSchedule schedule) {
            Shift shift = schedule != null ? schedule.getShift() : null;
            Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
            Long departmentId = user != null ? user.getDepartmentId() : null;
            EffectiveDayRule baseRule = resolve(branchId, departmentId, date, shift);
            return applyScheduleLifoOverride(branchId, departmentId, date, schedule, baseRule, allExceptions);
        }

        public boolean isScheduleOverridingDayOff(User user, LocalDate date, UserShiftSchedule schedule) {
            Shift shift = schedule != null ? schedule.getShift() : null;
            Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
            Long departmentId = user != null ? user.getDepartmentId() : null;
            EffectiveDayRule baseRule = resolve(branchId, departmentId, date, shift);
            return isManualOverrideWinning(branchId, departmentId, date, schedule, baseRule, allExceptions);
        }

        public boolean isWorkingDay(LocalDate date) {
            if (date == null) return false;
            return workingDayCache.computeIfAbsent(date, d -> resolveBaseWorkingDay(d, allExceptions));
        }

        public int countNominalWorkdaysInRange(User user, LocalDate startDate, LocalDate endDate) {
            if (startDate == null || endDate == null || endDate.isBefore(startDate)) {
                return 0;
            }
            Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
            Long departmentId = user != null ? user.getDepartmentId() : null;
            String key = (branchId == null ? "-" : branchId) + "|"
                    + (departmentId == null ? "-" : departmentId) + "|"
                    + startDate + "|" + endDate;
            return nominalWorkdaysCache.computeIfAbsent(key, ignored -> {
                int count = 0;
                for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
                    if (resolve(branchId, departmentId, d, null).countsInNominalWorkdays()) {
                        count++;
                    }
                }
                return count;
            });
        }
    }

    private boolean resolveBaseWorkingDay(LocalDate date, List<CalendarException> allExceptions) {
        if (workingDayService == null) {
            return false;
        }
        java.util.Optional<Boolean> preloaded = workingDayService.isWorkingDayFromPreloaded(date, allExceptions);
        if (preloaded != null && preloaded.isPresent()) {
            return preloaded.get();
        }
        return workingDayService.isWorkingDay(date);
    }

    /**
     * Phân giải quy tắc ngày hiệu lực theo đúng luật LIFO (Last-Write-Wins) giữa {@code calendar_exceptions}
     * và bản ghi phân ca cụ thể {@link UserShiftSchedule}:
     * <ul>
     *   <li>Nếu phân ca thủ công có {@code updatedAt} <b>sau</b> ngoại lệ nghỉ (hoặc trên ngày nghỉ cuối tuần),
     *       phân ca đến sau thắng và mở lại trạng thái làm việc cho đúng ca đó.</li>
     *   <li>Nếu ngoại lệ đến sau (hoặc ca tự động sinh có {@code updatedAt == null}), ngoại lệ thắng.</li>
     * </ul>
     */
    public EffectiveDayRule resolveForSchedule(User user, LocalDate date, UserShiftSchedule schedule) {
        Shift shift = schedule != null ? schedule.getShift() : null;
        Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
        Long departmentId = user != null ? user.getDepartmentId() : null;
        List<CalendarException> allExceptions = loadAllExceptions();
        EffectiveDayRule baseRule = resolveWithExceptions(branchId, departmentId, date, shift, allExceptions, null);
        return applyScheduleLifoOverride(branchId, departmentId, date, schedule, baseRule, allExceptions);
    }

    public boolean isScheduleOverridingDayOff(User user, LocalDate date, UserShiftSchedule schedule) {
        Shift shift = schedule != null ? schedule.getShift() : null;
        Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
        Long departmentId = user != null ? user.getDepartmentId() : null;
        List<CalendarException> allExceptions = loadAllExceptions();
        EffectiveDayRule baseRule = resolveWithExceptions(branchId, departmentId, date, shift, allExceptions, null);
        return isManualOverrideWinning(branchId, departmentId, date, schedule, baseRule, allExceptions);
    }

    private boolean isManualOverrideWinning(
            Long branchId,
            Long departmentId,
            LocalDate date,
            UserShiftSchedule schedule,
            EffectiveDayRule baseRule,
            List<CalendarException> allExceptions
    ) {
        if (schedule == null || schedule.getShift() == null || schedule.getUpdatedAt() == null) {
            return false;
        }
        if (baseRule == null || baseRule.isWorkingDay()) {
            return false;
        }
        Long shiftId = schedule.getShift().getId();
        CalendarException topEx = findWinningException(allExceptions, date, branchId, departmentId, shiftId);
        if (topEx == null) {
            // Ngày nghỉ cuối tuần thông thường: phân ca thủ công (updatedAt != null) luôn đến sau lịch mặc định
            return true;
        }
        LocalDateTime exceptionTs = resolveExceptionTimestamp(topEx);
        return exceptionTs == null || schedule.getUpdatedAt().isAfter(exceptionTs);
    }

    private EffectiveDayRule applyScheduleLifoOverride(
            Long branchId,
            Long departmentId,
            LocalDate date,
            UserShiftSchedule schedule,
            EffectiveDayRule baseRule,
            List<CalendarException> allExceptions
    ) {
        if (!isManualOverrideWinning(branchId, departmentId, date, schedule, baseRule, allExceptions)) {
            return baseRule;
        }
        Shift shift = schedule.getShift();
        long baseMinutes = calculateShiftBaseMinutes(shift);
        String title = (schedule.getNote() != null && !schedule.getNote().isBlank())
                ? schedule.getNote().trim()
                : "Phân ca điều chỉnh";
        return new EffectiveDayRule(
                null,
                title,
                true,
                true,
                shift.getStartTime(),
                shift.getEndTime(),
                baseMinutes,
                baseMinutes,
                0L,
                DEFAULT_EXCUSE_PAY_RATE,
                false,
                baseRule.otDayType() != null ? baseRule.otDayType() : "WORKDAY",
                false,
                false,
                false
        );
    }

    private LocalDateTime resolveExceptionTimestamp(CalendarException ex) {
        if (ex == null) return null;
        if (ex.getUpdatedAt() != null) return ex.getUpdatedAt().toLocalDateTime();
        if (ex.getCreatedAt() != null) return ex.getCreatedAt().toLocalDateTime();
        return null;
    }

    /**
     * Phân giải quy tắc ngày hiệu lực theo phạm vi (chi nhánh, phòng ban, ngày, ca làm việc).
     */
    public EffectiveDayRule resolve(Long branchId, Long departmentId, LocalDate date, Shift shift) {
        List<CalendarException> allExceptions = loadAllExceptions();
        return resolveWithExceptions(branchId, departmentId, date, shift, allExceptions, null);
    }

    /**
     * Đếm số ngày công chuẩn (mẫu số nominalWorkdays) trong tháng của nhân viên theo phạm vi chi nhánh/phòng ban.
     */
    public int countNominalWorkdaysInMonth(User user, int month, int year) {
        YearMonth ym = YearMonth.of(year, month);
        return countNominalWorkdaysInRange(user, ym.atDay(1), ym.atEndOfMonth());
    }

    /**
     * Đếm số ngày công chuẩn (mẫu số nominalWorkdays) của nhân viên trong khoảng [startDate, endDate]
     * theo phạm vi chi nhánh/phòng ban (hỗ trợ kỳ chốt công nối tiếp linh hoạt).
     */
    public int countNominalWorkdaysInRange(User user, LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null || endDate.isBefore(startDate)) {
            return 0;
        }
        Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
        Long departmentId = user != null ? user.getDepartmentId() : null;
        List<CalendarException> allExceptions = loadAllExceptions();

        int count = 0;
        Map<LocalDate, Boolean> workingDayCache = new HashMap<>();
        for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
            EffectiveDayRule rule = resolveWithExceptions(branchId, departmentId, d, null, allExceptions, workingDayCache);
            if (rule.countsInNominalWorkdays()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Tính số phút làm việc tiêu chuẩn trong khung giờ hiệu lực {@code [effectiveStart, effectiveEnd]}
     * (đã kẹp checkIn/checkOut và trừ phần giao với giờ nghỉ giữa ca).
     */
    public int calculateRegularWorkedMinutes(
            LocalDate date,
            LocalDateTime checkIn,
            LocalDateTime checkOut,
            Shift shift,
            EffectiveDayRule rule
    ) {
        if (date == null || checkIn == null || checkOut == null || rule == null
                || !rule.isWorkingDay()
                || rule.effectiveStart() == null || rule.effectiveEnd() == null
                || !checkOut.isAfter(checkIn)) {
            return 0;
        }

        LocalDateTime windowStart = date.atTime(rule.effectiveStart());
        boolean overnightWindow = !rule.effectiveEnd().isAfter(rule.effectiveStart());
        LocalDateTime windowEnd = overnightWindow
                ? date.plusDays(1).atTime(rule.effectiveEnd())
                : date.atTime(rule.effectiveEnd());

        LocalDateTime clampedStart = checkIn.isAfter(windowStart) ? checkIn : windowStart;
        LocalDateTime clampedEnd = checkOut.isBefore(windowEnd) ? checkOut : windowEnd;
        if (!clampedEnd.isAfter(clampedStart)) {
            return 0;
        }

        long workedMinutes = Duration.between(clampedStart, clampedEnd).toMinutes();
        if (shift != null) {
            if (shift.getBreakStartTime() != null && shift.getBreakEndTime() != null) {
                LocalDateTime[] breakWindow = resolveBreakDateTimeWindow(
                        date, rule.effectiveStart(), overnightWindow, shift.getBreakStartTime(), shift.getBreakEndTime()
                );
                long breakOverlap = overlapMinutes(clampedStart, clampedEnd, breakWindow[0], breakWindow[1]);
                workedMinutes = Math.max(0L, workedMinutes - breakOverlap);
            } else if (shift.getBreakDurationMinutes() != null && shift.getBreakDurationMinutes() > 0) {
                boolean unchangedWindow = shift.getStartTime() != null && shift.getEndTime() != null
                        && shift.getStartTime().equals(rule.effectiveStart())
                        && shift.getEndTime().equals(rule.effectiveEnd());
                if (unchangedWindow) {
                    workedMinutes = Math.max(0L, workedMinutes - shift.getBreakDurationMinutes());
                }
            }
        }
        return (int) Math.max(0L, workedMinutes);
    }

    /**
     * Tính tổng số phút được hưởng lương của ngày dựa trên {@link EffectiveDayRule} và số phút làm thực tế trong khung.
     */
    public long calculatePaidMinutes(EffectiveDayRule rule, long regularWorkedMinutes) {
        if (rule == null) {
            return 0L;
        }
        long worked = Math.max(0L, regularWorkedMinutes);
        BigDecimal rate = normalizePayRate(rule.excusePayRate());

        if (!rule.isWorkingDay()) {
            if (!rule.countsInNominalWorkdays()) {
                // Nghỉ lễ / nghỉ hoán đổi đã trừ mẫu số nominalWorkdays -> không cộng vào tử số
                return 0L;
            }
            // Ngừng việc (bão lũ, sự cố...) vẫn tính vào mẫu số nominalWorkdays -> hưởng theo excusePayRate
            return roundMinutes(rule.baseMinutes(), rate);
        }

        // Ngày có đi làm nhưng bắt buộc phải có mặt mà nhân viên vắng hoàn toàn -> không cộng khống excusedMinutes
        if (rule.requiredMinutes() > 0L && worked <= 0L) {
            return 0L;
        }

        long paidExcused = roundMinutes(rule.excusedMinutes(), rate);
        long total = worked + paidExcused;
        return rule.baseMinutes() > 0L ? Math.min(rule.baseMinutes(), total) : total;
    }

    /**
     * Tính số phút đi muộn theo khung giờ hiệu lực và thời gian ân hạn.
     */
    public int calculateLateMinutes(
            LocalDate date,
            LocalDateTime checkIn,
            EffectiveDayRule rule,
            int gracePeriodMinutes
    ) {
        if (date == null || checkIn == null || rule == null
                || !rule.isWorkingDay()
                || rule.effectiveStart() == null
                || rule.waiveLate()) {
            return 0;
        }
        int grace = Math.max(0, gracePeriodMinutes);
        LocalDateTime expectedStart = date.atTime(rule.effectiveStart());
        LocalDateTime graceDeadline = expectedStart.plusMinutes(grace);
        if (!checkIn.isAfter(graceDeadline)) {
            return 0;
        }
        return (int) Math.max(0L, Duration.between(expectedStart, checkIn).toMinutes());
    }

    /**
     * Tính số phút về sớm theo khung giờ hiệu lực.
     */
    public int calculateEarlyMinutes(
            LocalDate date,
            LocalDateTime checkOut,
            EffectiveDayRule rule
    ) {
        if (date == null || checkOut == null || rule == null
                || !rule.isWorkingDay()
                || rule.effectiveStart() == null
                || rule.effectiveEnd() == null
                || rule.waiveEarlyLeave()) {
            return 0;
        }
        boolean overnightWindow = !rule.effectiveEnd().isAfter(rule.effectiveStart());
        LocalDateTime expectedEnd = overnightWindow
                ? date.plusDays(1).atTime(rule.effectiveEnd())
                : date.atTime(rule.effectiveEnd());
        if (!checkOut.isBefore(expectedEnd)) {
            return 0;
        }
        return (int) Math.max(0L, Duration.between(checkOut, expectedEnd).toMinutes());
    }

    private List<CalendarException> loadAllExceptions() {
        if (calendarExceptionRepository == null) {
            return List.of();
        }
        List<CalendarException> list = calendarExceptionRepository.findAllByOrderByStartDateAsc();
        return list == null ? List.of() : list;
    }

    private EffectiveDayRule resolveWithExceptions(
            Long branchId,
            Long departmentId,
            LocalDate date,
            Shift shift,
            List<CalendarException> allExceptions,
            Map<LocalDate, Boolean> workingDayCache
    ) {
        Long shiftId = shift != null ? shift.getId() : null;
        long baseMinutes = calculateShiftBaseMinutes(shift);

        CalendarException matched = findWinningException(allExceptions, date, branchId, departmentId, shiftId);
        if (matched == null) {
            boolean isWorkingDay = workingDayCache != null
                    ? workingDayCache.computeIfAbsent(date, d -> resolveBaseWorkingDay(d, allExceptions))
                    : resolveBaseWorkingDay(date, allExceptions);
            LocalTime effectiveStart = (isWorkingDay && shift != null) ? shift.getStartTime() : null;
            LocalTime effectiveEnd = (isWorkingDay && shift != null) ? shift.getEndTime() : null;
            long requiredMinutes = isWorkingDay ? baseMinutes : 0L;
            long excusedMinutes = Math.max(0L, baseMinutes - requiredMinutes);
            return new EffectiveDayRule(
                    null,
                    null,
                    isWorkingDay,
                    isWorkingDay,
                    effectiveStart,
                    effectiveEnd,
                    baseMinutes,
                    requiredMinutes,
                    excusedMinutes,
                    DEFAULT_EXCUSE_PAY_RATE,
                    false,
                    isWorkingDay ? "WORKDAY" : "REST_DAY",
                    false,
                    false,
                    false
            );
        }

        boolean isWorkingDay = Boolean.TRUE.equals(matched.getIsWorkingDay());
        boolean countsInNominalWorkdays = Boolean.TRUE.equals(matched.getCountsInNominalWorkdays());
        BigDecimal excusePayRate = normalizePayRate(matched.getExcusePayRate());
        boolean exemptAnnualLeave = Boolean.TRUE.equals(matched.getExemptAnnualLeave());
        String otDayType = normalizeOtDayType(matched.getOtDayType(), isWorkingDay);
        boolean waiveLate = Boolean.TRUE.equals(matched.getWaiveLate());
        boolean waiveEarlyLeave = Boolean.TRUE.equals(matched.getWaiveEarlyLeave());
        boolean allowRemoteWithoutGps = Boolean.TRUE.equals(matched.getAllowRemoteWithoutGps());

        if (!isWorkingDay || shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            long requiredMinutes = 0L;
            long excusedMinutes = Math.max(0L, baseMinutes - requiredMinutes);
            return new EffectiveDayRule(
                    matched.getId(),
                    matched.getTitle(),
                    isWorkingDay,
                    countsInNominalWorkdays,
                    null,
                    null,
                    baseMinutes,
                    requiredMinutes,
                    excusedMinutes,
                    excusePayRate,
                    exemptAnnualLeave,
                    otDayType,
                    waiveLate,
                    waiveEarlyLeave,
                    allowRemoteWithoutGps
            );
        }

        LocalTime effectiveStart = shift.getStartTime();
        LocalTime effectiveEnd = shift.getEndTime();
        boolean isOvernightShift = isOvernightShift(shift);

        // Bảo vệ ca đêm / lệch khung giờ: chỉ áp dụng override giờ cho ca không qua đêm
        // và khi [candidateStart, candidateEnd] hợp lệ (start < end) nằm gọn trong [shiftStart, shiftEnd].
        if (!isOvernightShift
                && (matched.getOverrideStartTime() != null || matched.getOverrideEndTime() != null)) {
            LocalTime candidateStart = matched.getOverrideStartTime() != null
                    ? matched.getOverrideStartTime()
                    : shift.getStartTime();
            LocalTime candidateEnd = matched.getOverrideEndTime() != null
                    ? matched.getOverrideEndTime()
                    : shift.getEndTime();
            if (candidateStart.isBefore(candidateEnd)
                    && !candidateStart.isBefore(shift.getStartTime())
                    && !candidateEnd.isAfter(shift.getEndTime())) {
                effectiveStart = candidateStart;
                effectiveEnd = candidateEnd;
            }
        }

        long requiredMinutes = isOvernightShift
                ? baseMinutes
                : calculateDayWindowMinutes(effectiveStart, effectiveEnd, shift);
        long excusedMinutes = Math.max(0L, baseMinutes - requiredMinutes);

        return new EffectiveDayRule(
                matched.getId(),
                matched.getTitle(),
                true,
                countsInNominalWorkdays,
                effectiveStart,
                effectiveEnd,
                baseMinutes,
                requiredMinutes,
                excusedMinutes,
                excusePayRate,
                exemptAnnualLeave,
                otDayType,
                waiveLate,
                waiveEarlyLeave,
                allowRemoteWithoutGps
        );
    }

    /**
     * Trả về danh sách mô tả ngắn gọn các tầng ngoại lệ cũ hơn đã bị đỉnh Stack đè lên tại ngày {@code date}
     * (để Chatbot và lịch sử giải thích rõ vì sao quy tắc cũ không còn hiệu lực).
     */
    public List<String> resolveOverriddenRuleSummaries(User user, LocalDate date, Shift shift) {
        Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
        Long departmentId = (user != null && user.getDepartmentEntity() != null) ? user.getDepartmentEntity().getId() : null;
        Long shiftId = shift != null ? shift.getId() : null;
        List<CalendarException> stack = exceptionStackResolver.resolveStack(
                loadAllExceptions(), date, branchId, departmentId, shiftId);
        if (stack.size() <= 1) {
            return List.of();
        }
        java.util.LinkedHashSet<String> summaries = new java.util.LinkedHashSet<>();
        for (int i = 1; i < stack.size(); i++) {
            CalendarException lower = stack.get(i);
            String title = (lower.getTitle() != null && !lower.getTitle().isBlank())
                    ? lower.getTitle().trim()
                    : "Quy tắc #" + lower.getId();
            String modeText = Boolean.TRUE.equals(lower.getIsWorkingDay()) ? "Đi làm" : "Nghỉ / Ngừng việc";
            summaries.add(title + " (" + modeText + ")");
        }
        return List.copyOf(summaries);
    }

    /**
     * Ủy quyền hoàn toàn cho {@link ExceptionStackResolver} (Overlay Stack LIFO thuần).
     */
    private CalendarException findWinningException(
            List<CalendarException> allExceptions,
            LocalDate date,
            Long branchId,
            Long departmentId,
            Long shiftId
    ) {
        return exceptionStackResolver.resolveTop(allExceptions, date, branchId, departmentId, shiftId);
    }

    private long calculateShiftBaseMinutes(Shift shift) {
        if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            return 0L;
        }
        boolean overnight = isOvernightShift(shift);
        if (!overnight) {
            return calculateDayWindowMinutes(shift.getStartTime(), shift.getEndTime(), shift);
        }
        long span = Duration.between(shift.getStartTime(), shift.getEndTime()).toMinutes();
        if (span <= 0) {
            span += MINUTES_PER_DAY;
        }
        long breakMinutes = 0L;
        if (shift.getBreakStartTime() != null && shift.getBreakEndTime() != null) {
            LocalDate refDate = LocalDate.of(2000, 1, 1);
            LocalDateTime shiftStartDt = refDate.atTime(shift.getStartTime());
            LocalDateTime shiftEndDt = refDate.plusDays(1).atTime(shift.getEndTime());
            LocalDateTime[] breakWindow = resolveBreakDateTimeWindow(
                    refDate, shift.getStartTime(), true, shift.getBreakStartTime(), shift.getBreakEndTime()
            );
            breakMinutes = overlapMinutes(shiftStartDt, shiftEndDt, breakWindow[0], breakWindow[1]);
        } else if (shift.getBreakDurationMinutes() != null && shift.getBreakDurationMinutes() > 0) {
            breakMinutes = shift.getBreakDurationMinutes();
        }
        return Math.max(0L, span - breakMinutes);
    }

    private long calculateDayWindowMinutes(LocalTime start, LocalTime end, Shift shift) {
        if (start == null || end == null || !end.isAfter(start)) {
            return 0L;
        }
        long span = Duration.between(start, end).toMinutes();
        long breakOverlap = 0L;
        if (shift != null && shift.getBreakStartTime() != null && shift.getBreakEndTime() != null
                && shift.getBreakEndTime().isAfter(shift.getBreakStartTime())) {
            LocalTime overlapStart = start.isAfter(shift.getBreakStartTime()) ? start : shift.getBreakStartTime();
            LocalTime overlapEnd = end.isBefore(shift.getBreakEndTime()) ? end : shift.getBreakEndTime();
            if (overlapEnd.isAfter(overlapStart)) {
                breakOverlap = Duration.between(overlapStart, overlapEnd).toMinutes();
            }
        } else if (shift != null && shift.getBreakDurationMinutes() != null && shift.getBreakDurationMinutes() > 0
                && start.equals(shift.getStartTime()) && end.equals(shift.getEndTime())) {
            breakOverlap = shift.getBreakDurationMinutes();
        }
        return Math.max(0L, span - breakOverlap);
    }

    private boolean isOvernightShift(Shift shift) {
        if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            return false;
        }
        return Boolean.TRUE.equals(shift.getIsOvernight()) || !shift.getEndTime().isAfter(shift.getStartTime());
    }

    private LocalDateTime[] resolveBreakDateTimeWindow(
            LocalDate date,
            LocalTime windowStart,
            boolean overnightWindow,
            LocalTime breakStart,
            LocalTime breakEnd
    ) {
        LocalDate breakStartDate = (overnightWindow && breakStart.isBefore(windowStart))
                ? date.plusDays(1)
                : date;
        LocalDateTime breakStartDt = breakStartDate.atTime(breakStart);
        LocalDateTime breakEndDt = breakEnd.isAfter(breakStart)
                ? breakStartDate.atTime(breakEnd)
                : breakStartDate.plusDays(1).atTime(breakEnd);
        return new LocalDateTime[]{breakStartDt, breakEndDt};
    }

    private long overlapMinutes(
            LocalDateTime startA,
            LocalDateTime endA,
            LocalDateTime startB,
            LocalDateTime endB
    ) {
        LocalDateTime maxStart = startA.isAfter(startB) ? startA : startB;
        LocalDateTime minEnd = endA.isBefore(endB) ? endA : endB;
        if (!minEnd.isAfter(maxStart)) {
            return 0L;
        }
        return Duration.between(maxStart, minEnd).toMinutes();
    }

    private BigDecimal normalizePayRate(BigDecimal raw) {
        if (raw == null) {
            return DEFAULT_EXCUSE_PAY_RATE;
        }
        if (raw.compareTo(ZERO_PAY_RATE) < 0) {
            return ZERO_PAY_RATE;
        }
        if (raw.compareTo(DEFAULT_EXCUSE_PAY_RATE) > 0) {
            return DEFAULT_EXCUSE_PAY_RATE;
        }
        return raw.setScale(2, RoundingMode.HALF_UP);
    }

    private String normalizeOtDayType(String raw, boolean isWorkingDay) {
        if (raw != null && VALID_OT_DAY_TYPES.contains(raw.trim().toUpperCase())) {
            return raw.trim().toUpperCase();
        }
        return isWorkingDay ? "WORKDAY" : "REST_DAY";
    }

    private long roundMinutes(long minutes, BigDecimal rate) {
        if (minutes <= 0L || rate == null || rate.compareTo(ZERO_PAY_RATE) <= 0) {
            return 0L;
        }
        return BigDecimal.valueOf(minutes)
                .multiply(rate)
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();
    }
}
