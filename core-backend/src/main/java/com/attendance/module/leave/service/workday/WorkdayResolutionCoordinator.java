package com.attendance.module.leave.service.workday;

import com.attendance.enums.WorkScheduleMode;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.leave.service.workday.rule.*;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * <b>Bộ Điều Phối Trung Tâm duy nhất (Facade Pattern)</b> cho toàn bộ miền Lịch – Ngày làm việc.
 *
 * <p>Kết hợp:
 * <ol>
 *   <li><b>Facade:</b> nạp batch ngữ cảnh 1 lần ({@code EmploymentProfile}, {@code UserShiftSchedule}, {@code LeaveRequestDay}).</li>
 *   <li><b>Overlay Stack (LIFO):</b> phân giải đỉnh Stack qua {@link EffectiveDayRuleService} / {@link ExceptionStackResolver}.</li>
 *   <li><b>Chain of Responsibility:</b> chạy chuỗi {@link DayStateRule} theo thứ tự ưu tiên cố định, trả về {@link ResolvedWorkday}.</li>
 * </ol>
 * Mọi module (Web, Chatbot, Đơn nghỉ phép, Bảng công) chỉ gọi Coordinator này — không tự ghép dữ liệu rời rạc.</p>
 */
@Service
public class WorkdayResolutionCoordinator {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final EffectiveDayRuleService effectiveDayRuleService;
    private final UserShiftScheduleRepository userShiftScheduleRepository;
    private final LeaveRequestDayRepository leaveRequestDayRepository;
    private final EmploymentProfileRepository employmentProfileRepository;
    private final List<DayStateRule> dayStateRules;

    @Autowired
    public WorkdayResolutionCoordinator(
            EffectiveDayRuleService effectiveDayRuleService,
            UserShiftScheduleRepository userShiftScheduleRepository,
            LeaveRequestDayRepository leaveRequestDayRepository,
            EmploymentProfileRepository employmentProfileRepository,
            List<DayStateRule> dayStateRules
    ) {
        this.effectiveDayRuleService = effectiveDayRuleService;
        this.userShiftScheduleRepository = userShiftScheduleRepository;
        this.leaveRequestDayRepository = leaveRequestDayRepository;
        this.employmentProfileRepository = employmentProfileRepository;
        this.dayStateRules = (dayStateRules == null || dayStateRules.isEmpty())
                ? defaultRules()
                : List.copyOf(dayStateRules);
    }

    public static List<DayStateRule> defaultRules() {
        return List.of(
                new PublicHolidayRule(),
                new StopWorkExcusedRule(),
                new AdjustedOffRule(),
                new ApprovedLeaveRule(),
                new AssignedWorkdayRule(),
                new RotatingShiftOffRule(),
                new UnscheduledWorkdayRule(),
                new WeeklyRestRule()
        );
    }

    @Transactional(readOnly = true)
    public ResolvedWorkday resolveDay(User user, LocalDate date) {
        List<ResolvedWorkday> list = resolveRange(user, date, date);
        return list.isEmpty() ? null : list.get(0);
    }

    @Transactional(readOnly = true)
    public List<ResolvedWorkday> resolveRange(User user, LocalDate start, LocalDate end) {
        if (start == null) {
            return List.of();
        }
        LocalDate effectiveEnd = (end == null || end.isBefore(start)) ? start : end;
        Long userId = user != null ? user.getId() : null;

        WorkScheduleMode mode = resolveScheduleMode(userId);
        Map<LocalDate, List<UserShiftSchedule>> schedulesByDate = loadSchedulesByDate(userId, start, effectiveEnd);
        boolean hasRosterInPeriod = !schedulesByDate.isEmpty();
        Set<LocalDate> approvedLeaveDates = loadApprovedLeaveDates(userId, start, effectiveEnd);

        List<ResolvedWorkday> result = new ArrayList<>();
        LocalDate cur = start;
        int guard = 0;
        while (!cur.isAfter(effectiveEnd) && guard++ < 366) {
            List<UserShiftSchedule> daySchedules = schedulesByDate.getOrDefault(cur, List.of());
            Shift primaryShift = !daySchedules.isEmpty() ? daySchedules.get(0).getShift() : null;
            EffectiveDayRule rule = effectiveDayRuleService.resolve(user, cur, primaryShift);

            WorkdayResolutionContext ctx = new WorkdayResolutionContext(
                    user,
                    cur,
                    mode,
                    rule,
                    daySchedules,
                    primaryShift,
                    hasRosterInPeriod,
                    approvedLeaveDates.contains(cur)
            );
            DayStateOutcome outcome = evaluateChain(ctx);
            String ruleTitle = ctx.ruleTitle();
            String note = buildNote(rule, primaryShift, ruleTitle);
            List<String> overriddenRules = effectiveDayRuleService.resolveOverriddenRuleSummaries(user, cur, primaryShift);

            result.add(new ResolvedWorkday(
                    cur,
                    outcome.dayState(),
                    mode,
                    outcome.dayState().isDayOff(),
                    rule.isWorkingDay(),
                    outcome.dayState().isPublicHoliday(),
                    ctx.hasException(),
                    rule.countsInNominalWorkdays(),
                    outcome.displayLabel(),
                    ruleTitle,
                    note,
                    rule,
                    daySchedules,
                    primaryShift,
                    ctx.hasApprovedLeave(),
                    overriddenRules
            ));
            cur = cur.plusDays(1);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public int countNominalWorkdays(User user, int month, int year) {
        return effectiveDayRuleService.countNominalWorkdaysInMonth(user, month, year);
    }

    private DayStateOutcome evaluateChain(WorkdayResolutionContext ctx) {
        for (DayStateRule rule : dayStateRules) {
            Optional<DayStateOutcome> matched = rule.tryResolve(ctx);
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        return new DayStateOutcome(DayState.WEEKLY_REST, "Ngày nghỉ cuối tuần");
    }

    private WorkScheduleMode resolveScheduleMode(Long userId) {
        if (userId == null || employmentProfileRepository == null) {
            return WorkScheduleMode.STANDARD_FIXED;
        }
        return employmentProfileRepository.findByUserId(userId)
                .map(EmploymentProfile::getWorkScheduleMode)
                .orElse(WorkScheduleMode.STANDARD_FIXED);
    }

    private Map<LocalDate, List<UserShiftSchedule>> loadSchedulesByDate(Long userId, LocalDate start, LocalDate end) {
        if (userId == null || userShiftScheduleRepository == null) {
            return Map.of();
        }
        List<UserShiftSchedule> rows = userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                userId, Date.valueOf(start), Date.valueOf(end));
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        Map<LocalDate, List<UserShiftSchedule>> byDate = new LinkedHashMap<>();
        for (UserShiftSchedule row : rows) {
            if (row != null && row.getScheduleDate() != null) {
                byDate.computeIfAbsent(row.getScheduleDate().toLocalDate(), k -> new ArrayList<>()).add(row);
            }
        }
        return byDate;
    }

    private Set<LocalDate> loadApprovedLeaveDates(Long userId, LocalDate start, LocalDate end) {
        if (userId == null || leaveRequestDayRepository == null) {
            return Set.of();
        }
        try {
            List<LocalDate> dates = leaveRequestDayRepository.findApprovedLeaveDatesForUserBetween(userId, start, end);
            return (dates == null || dates.isEmpty()) ? Set.of() : new HashSet<>(dates);
        } catch (Exception ignored) {
            return Set.of();
        }
    }

    private String buildNote(EffectiveDayRule rule, Shift primaryShift, String ruleTitle) {
        if (rule == null) {
            return null;
        }
        List<String> parts = new ArrayList<>();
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
            parts.add("Giờ hiệu lực: " + rule.effectiveStart().format(TIME_FMT)
                    + " - " + rule.effectiveEnd().format(TIME_FMT));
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
}
