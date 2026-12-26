package com.attendance.module.leave.service.workday;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.WorkScheduleMode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.EffectiveDayRuleService.EffectiveDayRule;
import com.attendance.module.leave.service.workday.rule.*;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final EffectiveDayRuleService effectiveDayRuleService;
    private final UserShiftScheduleRepository userShiftScheduleRepository;
    private final LeaveRequestDayRepository leaveRequestDayRepository;
    private final EmploymentProfileRepository employmentProfileRepository;
    private final List<DayStateRule> dayStateRules;

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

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
        Map<LocalDate, List<EmployeeRequest>> approvedOtByDate = loadApprovedOvertimeByDate(userId, start, effectiveEnd);
        Map<Long, Shift> otShiftsById = loadOvertimeShifts(approvedOtByDate);
        EffectiveDayRuleService.PeriodRuleResolver ruleResolver = effectiveDayRuleService != null
                ? effectiveDayRuleService.preloadResolver()
                : null;

        List<ResolvedWorkday> result = new ArrayList<>();
        LocalDate cur = start;
        int guard = 0;
        while (!cur.isAfter(effectiveEnd) && guard++ < 366) {
            List<UserShiftSchedule> rawDaySchedules = schedulesByDate.getOrDefault(cur, List.of());
            Shift rawPrimaryShift = !rawDaySchedules.isEmpty() ? rawDaySchedules.get(0).getShift() : null;
            EffectiveDayRule baseDayRule = ruleResolver != null
                    ? ruleResolver.resolve(user, cur, rawPrimaryShift)
                    : effectiveDayRuleService.resolve(user, cur, rawPrimaryShift);

            // Phân giải LIFO từng ca: chỉ giữ các ca thực sự có hiệu lực (loại ca cũ bị ngoại lệ nghỉ đè,
            // giữ ca phân thủ công đến SAU ngoại lệ nghỉ)
            List<UserShiftSchedule> activeRegularSchedules = new ArrayList<>();
            List<ResolvedShift> effectiveShifts = new ArrayList<>();
            UserShiftSchedule winningManualSchedule = null;
            EffectiveDayRule winningManualRule = null;

            for (UserShiftSchedule s : rawDaySchedules) {
                if (s == null || s.getShift() == null) continue;
                EffectiveDayRule shiftRule = ruleResolver != null
                        ? ruleResolver.resolveForSchedule(user, cur, s)
                        : effectiveDayRuleService.resolveForSchedule(user, cur, s);
                boolean overridesDayOff = ruleResolver != null
                        ? ruleResolver.isScheduleOverridingDayOff(user, cur, s)
                        : effectiveDayRuleService.isScheduleOverridingDayOff(user, cur, s);

                if (shiftRule != null && (shiftRule.isWorkingDay() || shiftRule.countsInNominalWorkdays())) {
                    activeRegularSchedules.add(s);
                    if (overridesDayOff && winningManualSchedule == null) {
                        winningManualSchedule = s;
                        winningManualRule = shiftRule;
                    }
                    Shift sh = s.getShift();
                    String st = sh.getStartTime() != null ? sh.getStartTime().format(TIME_FMT) : "";
                    String et = sh.getEndTime() != null ? sh.getEndTime().format(TIME_FMT) : "";
                    String effSt = (shiftRule.isWorkingDay() && shiftRule.effectiveStart() != null)
                            ? shiftRule.effectiveStart().format(TIME_FMT) : null;
                    String effEt = (shiftRule.isWorkingDay() && shiftRule.effectiveEnd() != null)
                            ? shiftRule.effectiveEnd().format(TIME_FMT) : null;
                    effectiveShifts.add(new ResolvedShift(
                            s.getId() != null ? String.valueOf(s.getId()) : "sched-" + sh.getId(),
                            s.getId(),
                            sh.getId(),
                            sh.getShiftCode(),
                            sh.getShiftName(),
                            st,
                            et,
                            effSt,
                            effEt,
                            false,
                            null,
                            null,
                            null,
                            overridesDayOff,
                            shiftRule.allowRemoteWithoutGps(),
                            shiftRule.waiveLate(),
                            shiftRule.waiveEarlyLeave(),
                            s.getNote()
                    ));
                }
            }

            // Gộp toàn bộ đơn tăng ca (OVERTIME) đã phê duyệt vào cùng 1 nguồn sự thật (không bỏ qua khi trùng shiftId)
            Set<Long> addedOtRequestIds = new HashSet<>();
            for (EmployeeRequest ot : approvedOtByDate.getOrDefault(cur, List.of())) {
                if (ot == null || (ot.getId() != null && !addedOtRequestIds.add(ot.getId()))) continue;
                EmployeeRequestPayload.LeavePayload otPayload = EmployeeRequestPayload.parseLeave(ot.getPayloadJson());
                Long otShiftId = otPayload.otShiftId();
                if (otShiftId == null) continue;
                Shift otShift = otShiftsById.get(otShiftId);
                if (otShift == null) continue;
                String st = otPayload.otStartLocalDateTime() != null
                        ? otPayload.otStartLocalDateTime().format(TIME_FMT)
                        : (otShift.getStartTime() != null ? otShift.getStartTime().format(TIME_FMT) : "");
                String et = otPayload.otEndLocalDateTime() != null
                        ? otPayload.otEndLocalDateTime().format(TIME_FMT)
                        : (otShift.getEndTime() != null ? otShift.getEndTime().format(TIME_FMT) : "");
                effectiveShifts.add(new ResolvedShift(
                        "ot-" + ot.getId(),
                        null,
                        otShift.getId(),
                        otShift.getShiftCode(),
                        otShift.getShiftName(),
                        st,
                        et,
                        null,
                        null,
                        true,
                        ot.getId(),
                        otPayload.otStartAt(),
                        otPayload.otEndAt(),
                        false,
                        false,
                        false,
                        false,
                        "Tăng ca đã duyệt"
                ));
            }

            EffectiveDayRule effectiveDayRule = winningManualRule != null ? winningManualRule : baseDayRule;
            Shift effectivePrimaryShift = winningManualSchedule != null
                    ? winningManualSchedule.getShift()
                    : (!activeRegularSchedules.isEmpty() ? activeRegularSchedules.get(0).getShift() : rawPrimaryShift);
            boolean hasApprovedLeaveOnDay = approvedLeaveDates.contains(cur);

            WorkdayResolutionContext ctx = new WorkdayResolutionContext(
                    user,
                    cur,
                    mode,
                    effectiveDayRule,
                    activeRegularSchedules,
                    effectivePrimaryShift,
                    hasRosterInPeriod,
                    hasApprovedLeaveOnDay
            );
            DayStateOutcome outcome = evaluateChain(ctx);
            boolean hasOverride = ctx.hasException() || winningManualSchedule != null;
            String displayLabel = (winningManualSchedule != null && outcome.dayState() == DayState.WORKDAY_ASSIGNED)
                    ? "Ngày làm việc điều chỉnh"
                    : outcome.displayLabel();
            String ruleTitle = ctx.ruleTitle();
            String note = buildNote(effectiveDayRule, effectivePrimaryShift, ruleTitle);
            List<String> overriddenRules = new ArrayList<>(
                    effectiveDayRuleService.resolveOverriddenRuleSummaries(user, cur, effectivePrimaryShift));
            if (winningManualSchedule != null && baseDayRule != null && baseDayRule.exceptionId() != null) {
                String supersededLabel = (baseDayRule.title() != null && !baseDayRule.title().isBlank())
                        ? baseDayRule.title().trim()
                        : "Ngoại lệ ngày nghỉ";
                overriddenRules.add(0, supersededLabel + " (bị đè bởi phân ca sau đó)");
            }

            result.add(new ResolvedWorkday(
                    cur,
                    outcome.dayState(),
                    mode,
                    outcome.dayState().isDayOff(),
                    effectiveDayRule.isWorkingDay(),
                    outcome.dayState().isPublicHoliday(),
                    hasOverride,
                    effectiveDayRule.countsInNominalWorkdays(),
                    displayLabel,
                    ruleTitle,
                    note,
                    effectiveDayRule,
                    activeRegularSchedules,
                    effectivePrimaryShift,
                    ctx.hasApprovedLeave(),
                    List.copyOf(overriddenRules),
                    List.copyOf(effectiveShifts)
            ));
            cur = cur.plusDays(1);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public int countNominalWorkdays(User user, int month, int year) {
        return effectiveDayRuleService.countNominalWorkdaysInMonth(user, month, year);
    }

    /**
     * Lọc danh sách phân ca thô theo đúng 1 chuẩn LIFO duy nhất:
     * chỉ giữ các ca thực sự còn hiệu lực (loại bỏ các ca cũ đã bị ngoại lệ nghỉ đè).
     * Dùng chung cho màn hình Quản lý phân ca, kiểm tra trùng ca và kiểm tra đơn tăng ca.
     */
    @Transactional(readOnly = true)
    public List<UserShiftSchedule> filterEffectiveSchedules(Collection<UserShiftSchedule> rawSchedules) {
        if (rawSchedules == null || rawSchedules.isEmpty()) {
            return List.of();
        }
        EffectiveDayRuleService.PeriodRuleResolver ruleResolver = effectiveDayRuleService != null
                ? effectiveDayRuleService.preloadResolver()
                : null;
        List<UserShiftSchedule> effective = new ArrayList<>(rawSchedules.size());
        for (UserShiftSchedule s : rawSchedules) {
            if (s == null || s.getShift() == null || s.getScheduleDate() == null) {
                continue;
            }
            if (isScheduleEffectiveUnderLifo(s.getUser(), s.getScheduleDate().toLocalDate(), s, ruleResolver)) {
                effective.add(s);
            }
        }
        return effective;
    }

    /**
     * Đầu mối duy nhất kiểm tra trùng ca / chồng lấn khung giờ khi phân ca hoặc đổi ca.
     * <ul>
     *   <li>Chặn trùng chính ca đó đang còn hiệu lực trong cùng ngày (trừ {@code excludedShiftIdOnSameDate} khi đổi ca).</li>
     *   <li>Chỉ cho phép ghi đè cùng ca nếu bản ghi cũ trong DB đã bị ngoại lệ nghỉ đè theo LIFO.</li>
     *   <li>Chặn chồng lấn khung giờ với mọi ca còn hiệu lực trong cửa sổ {@code [D-1, D+1]} (kể cả ca đêm qua 00:00).</li>
     *   <li>Chặn chồng lấn khung giờ với đơn tăng ca ({@code OVERTIME}) đã phê duyệt.</li>
     * </ul>
     */
    @Transactional(readOnly = true)
    public void assertCanAssignShift(User user, Shift candidateShift, LocalDate workDate, Long excludedShiftIdOnSameDate) {
        if (user == null || user.getId() == null || candidateShift == null || workDate == null
                || candidateShift.getStartTime() == null || candidateShift.getEndTime() == null) {
            return;
        }
        TimeWindow candWindow = toShiftWindow(workDate, candidateShift);
        EffectiveDayRuleService.PeriodRuleResolver ruleResolver = effectiveDayRuleService != null
                ? effectiveDayRuleService.preloadResolver()
                : null;

        List<UserShiftSchedule> nearby = userShiftScheduleRepository != null
                ? userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                        user.getId(), Date.valueOf(workDate.minusDays(1)), Date.valueOf(workDate.plusDays(1)))
                : List.of();

        if (nearby != null) {
            for (UserShiftSchedule existing : nearby) {
                if (existing == null || existing.getShift() == null || existing.getScheduleDate() == null) {
                    continue;
                }
                LocalDate exDate = existing.getScheduleDate().toLocalDate();
                Shift exShift = existing.getShift();
                if (exDate.equals(workDate) && excludedShiftIdOnSameDate != null
                        && Objects.equals(exShift.getId(), excludedShiftIdOnSameDate)) {
                    continue;
                }
                if (!isScheduleEffectiveUnderLifo(user, exDate, existing, ruleResolver)) {
                    continue;
                }
                if (exDate.equals(workDate) && Objects.equals(exShift.getId(), candidateShift.getId())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Nhân viên đã được phân ca " + shiftLabel(candidateShift)
                                    + " trong ngày " + workDate.format(DATE_FMT));
                }
                if (exShift.getStartTime() == null || exShift.getEndTime() == null) {
                    continue;
                }
                TimeWindow exWindow = toShiftWindow(exDate, exShift);
                if (overlaps(candWindow.start(), candWindow.end(), exWindow.start(), exWindow.end())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Khung giờ ca " + shiftLabel(candidateShift)
                                    + " (" + candWindow.start().format(TIME_FMT) + " - " + candWindow.end().format(TIME_FMT) + ")"
                                    + " bị trùng với ca " + shiftLabel(exShift)
                                    + " ngày " + exDate.format(DATE_FMT)
                                    + " (" + exWindow.start().format(TIME_FMT) + " - " + exWindow.end().format(TIME_FMT) + ")");
                }
            }
        }

        if (employeeRequestRepository != null) {
            List<EmployeeRequest> approvedOts = employeeRequestRepository
                    .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                            EmployeeRequestType.OVERTIME,
                            user.getId(),
                            List.of(ApprovalStatus.APPROVED),
                            Date.valueOf(workDate.plusDays(1)),
                            Date.valueOf(workDate.minusDays(1)));
            if (approvedOts != null) {
                for (EmployeeRequest ot : approvedOts) {
                    if (ot == null) continue;
                    EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(ot.getPayloadJson());
                    LocalDateTime otStart = payload.otStartLocalDateTime();
                    LocalDateTime otEnd = payload.otEndLocalDateTime();
                    if (otStart == null || otEnd == null || !otEnd.isAfter(otStart)) continue;
                    if (overlaps(candWindow.start(), candWindow.end(), otStart, otEnd)) {
                        throw new AppException(ErrorCode.VALIDATION_FAILED,
                                "Khung giờ ca " + shiftLabel(candidateShift)
                                        + " bị trùng với đơn tăng ca (OT) đã duyệt ("
                                        + otStart.format(DT_FMT) + " - " + otEnd.format(DT_FMT) + ")");
                    }
                }
            }
        }
    }

    /**
     * Đầu mối duy nhất kiểm tra trùng ca / trùng giờ khi nộp đơn tăng ca ({@code OVERTIME}).
     * Chỉ so với các ca chính đang còn hiệu lực theo LIFO (bỏ qua ca cũ đã bị ngoại lệ nghỉ đè)
     * và các đơn OT {@code PENDING}/{@code APPROVED} khác.
     */
    @Transactional(readOnly = true)
    public void assertCanScheduleOvertime(
            User user,
            Shift otShift,
            LocalDate startDate,
            LocalDateTime otStartAt,
            LocalDateTime otEndAt,
            Long excludedRequestId
    ) {
        if (user == null || user.getId() == null || otShift == null || startDate == null
                || otStartAt == null || otEndAt == null
                || otShift.getStartTime() == null || otShift.getEndTime() == null) {
            return;
        }
        TimeWindow otShiftWindow = toShiftWindow(startDate, otShift);
        EffectiveDayRuleService.PeriodRuleResolver ruleResolver = effectiveDayRuleService != null
                ? effectiveDayRuleService.preloadResolver()
                : null;

        LocalDate queryEnd = otEndAt.toLocalDate().isAfter(startDate) ? otEndAt.toLocalDate().plusDays(1) : startDate.plusDays(1);
        List<UserShiftSchedule> nearby = userShiftScheduleRepository != null
                ? userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                        user.getId(), Date.valueOf(startDate.minusDays(1)), Date.valueOf(queryEnd))
                : List.of();

        if (nearby != null) {
            for (UserShiftSchedule assigned : nearby) {
                if (assigned == null || assigned.getShift() == null || assigned.getScheduleDate() == null) {
                    continue;
                }
                LocalDate exDate = assigned.getScheduleDate().toLocalDate();
                if (!isScheduleEffectiveUnderLifo(user, exDate, assigned, ruleResolver)) {
                    continue;
                }
                Shift mainShift = assigned.getShift();
                if (exDate.equals(startDate) && Objects.equals(otShift.getId(), mainShift.getId())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Ca làm thêm không được trùng với ca chính đã phân cho nhân viên");
                }
                if (mainShift.getStartTime() == null || mainShift.getEndTime() == null) {
                    continue;
                }
                TimeWindow mainWindow = toShiftWindow(exDate, mainShift);
                if (overlaps(otShiftWindow.start(), otShiftWindow.end(), mainWindow.start(), mainWindow.end())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Khung giờ của ca làm thêm bị trùng với ca chính đã phân cho nhân viên");
                }
                if (overlaps(otStartAt, otEndAt, mainWindow.start(), mainWindow.end())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Giờ làm thêm bị trùng với ca chính đã phân cho nhân viên");
                }
            }
        }

        if (employeeRequestRepository != null) {
            List<EmployeeRequest> candidateOts = employeeRequestRepository
                    .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                            EmployeeRequestType.OVERTIME,
                            user.getId(),
                            List.of(ApprovalStatus.PENDING, ApprovalStatus.APPROVED),
                            Date.valueOf(otEndAt.toLocalDate()),
                            Date.valueOf(otStartAt.toLocalDate().minusDays(1)));
            if (candidateOts != null) {
                for (EmployeeRequest existing : candidateOts) {
                    if (existing == null || (excludedRequestId != null && excludedRequestId.equals(existing.getId()))) {
                        continue;
                    }
                    EmployeeRequestPayload.LeavePayload p = EmployeeRequestPayload.parseLeave(existing.getPayloadJson());
                    LocalDateTime exStart = p.otStartLocalDateTime();
                    LocalDateTime exEnd = p.otEndLocalDateTime();
                    if (exStart != null && exEnd != null && overlaps(exStart, exEnd, otStartAt, otEndAt)) {
                        throw new AppException(ErrorCode.LEAVE_DATE_OVERLAPPING);
                    }
                }
            }
        }
    }

    /** Helper cho kiểm thử thuần Mockito không cần Spring container. */
    public static WorkdayResolutionCoordinator standaloneConflictChecker(
            EffectiveDayRuleService effectiveDayRuleService,
            UserShiftScheduleRepository scheduleRepository,
            EmployeeRequestRepository employeeRequestRepository
    ) {
        WorkdayResolutionCoordinator coordinator = new WorkdayResolutionCoordinator(
                effectiveDayRuleService, scheduleRepository, null, null, null);
        coordinator.employeeRequestRepository = employeeRequestRepository;
        return coordinator;
    }

    private boolean isScheduleEffectiveUnderLifo(
            User user,
            LocalDate workDate,
            UserShiftSchedule schedule,
            EffectiveDayRuleService.PeriodRuleResolver ruleResolver
    ) {
        if (effectiveDayRuleService == null && ruleResolver == null) {
            return true;
        }
        EffectiveDayRule rule = ruleResolver != null
                ? ruleResolver.resolveForSchedule(user, workDate, schedule)
                : effectiveDayRuleService.resolveForSchedule(user, workDate, schedule);
        return rule == null || rule.isWorkingDay() || rule.countsInNominalWorkdays();
    }

    private record TimeWindow(LocalDateTime start, LocalDateTime end) {}

    private static TimeWindow toShiftWindow(LocalDate workDate, Shift shift) {
        LocalDateTime start = workDate.atTime(shift.getStartTime());
        boolean overnight = !shift.getEndTime().isAfter(shift.getStartTime());
        LocalDateTime end = (overnight ? workDate.plusDays(1) : workDate).atTime(shift.getEndTime());
        return new TimeWindow(start, end);
    }

    private static boolean overlaps(LocalDateTime aStart, LocalDateTime aEnd, LocalDateTime bStart, LocalDateTime bEnd) {
        return aStart.isBefore(bEnd) && bStart.isBefore(aEnd);
    }

    private static String shiftLabel(Shift shift) {
        if (shift == null) return "";
        return shift.getShiftName() != null && !shift.getShiftName().isBlank()
                ? shift.getShiftName()
                : ("#" + shift.getId());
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

    private Map<LocalDate, List<EmployeeRequest>> loadApprovedOvertimeByDate(Long userId, LocalDate start, LocalDate end) {
        if (userId == null || employeeRequestRepository == null) {
            return Map.of();
        }
        try {
            List<EmployeeRequest> approvedOts = employeeRequestRepository
                    .findByRequestTypeAndUserIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                            EmployeeRequestType.OVERTIME,
                            userId,
                            List.of(ApprovalStatus.APPROVED),
                            Date.valueOf(end),
                            Date.valueOf(start));
            if (approvedOts == null || approvedOts.isEmpty()) {
                return Map.of();
            }
            Map<LocalDate, List<EmployeeRequest>> byDate = new HashMap<>();
            for (EmployeeRequest ot : approvedOts) {
                if (ot != null && ot.getStartDate() != null) {
                    byDate.computeIfAbsent(ot.getStartDate().toLocalDate(), k -> new ArrayList<>()).add(ot);
                }
            }
            return byDate;
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private Map<Long, Shift> loadOvertimeShifts(Map<LocalDate, List<EmployeeRequest>> approvedOtByDate) {
        if (shiftRepository == null || approvedOtByDate == null || approvedOtByDate.isEmpty()) {
            return Map.of();
        }
        Set<Long> shiftIds = new HashSet<>();
        for (List<EmployeeRequest> list : approvedOtByDate.values()) {
            for (EmployeeRequest ot : list) {
                EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(ot.getPayloadJson());
                if (payload.otShiftId() != null) {
                    shiftIds.add(payload.otShiftId());
                }
            }
        }
        if (shiftIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Shift> map = new HashMap<>();
        for (Shift sh : shiftRepository.findAllById(shiftIds)) {
            if (sh != null && sh.getId() != null) {
                map.put(sh.getId(), sh);
            }
        }
        return map;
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
