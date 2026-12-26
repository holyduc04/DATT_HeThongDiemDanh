package com.attendance.module.attendance.service;

import com.attendance.module.attendance.dto.TimesheetDepartmentDraftDTO;
import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.auth.model.User;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.workday.application.PeriodWindowService;
import com.attendance.module.workday.domain.model.ClosingBlocker;
import com.attendance.module.workday.domain.model.PeriodWindow;
import com.attendance.module.workday.domain.model.WorkdayFact;
import com.attendance.module.workday.domain.model.WorkdayOutcome;
import com.attendance.module.workday.domain.model.WorkdayResolutionAction;
import com.attendance.module.workday.domain.policy.PeriodRangeResolver;
import com.attendance.module.workday.domain.policy.WorkdayEvaluationEngine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TimesheetDraftService {
        private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

        private final UserShiftScheduleRepository scheduleRepository;
        private final AttendanceRepository attendanceRepository;
        private final UserRepository userRepository;
        private final EmploymentProfileRepository employmentProfileRepository;
        private final CalendarExceptionRepository calendarExceptionRepository;
        private final WorkingDayService workingDayService;
        private final EffectiveDayRuleService effectiveDayRuleService;
        @org.springframework.beans.factory.annotation.Autowired(required = false)
        private EmployeeRequestRepository employeeRequestRepository;
        @org.springframework.beans.factory.annotation.Autowired(required = false)
        private ShiftRepository shiftRepository;
        @org.springframework.beans.factory.annotation.Autowired(required = false)
        private PeriodWindowService periodWindowService;

        private final WorkdayEvaluationEngine workdayEvaluationEngine = new WorkdayEvaluationEngine();
        private final PeriodRangeResolver fallbackRangeResolver = new PeriodRangeResolver();

        private record ShiftKey(Long userId, LocalDate date, Long shiftId) {
        }

        private record EmployeeDateKey(Long userId, LocalDate date) {
        }

        private static final class DailyTotals {
                private Long userId;
                private String employeeName;
                private long scheduledShifts;
                private long recordedShifts;
                private long approvedLeaveShifts;
                private long absentShifts;
                private long unresolvedShifts;
                private long unmatchedAttendances;
                private long scheduledMinutes;
                private long recordedMinutes;
                private long overtimeMinutes;
                private final Set<String> notes = new LinkedHashSet<>();
                private final List<TimesheetDepartmentDraftDTO.ShiftDetail> shifts = new ArrayList<>();
        }

    /** Read-only operational preview; it does not create a payroll snapshot. */
    @Transactional(readOnly = true)
    public TimesheetDepartmentDraftDTO preview(TimesheetPeriod period, Long departmentId) {
        return preview(period, departmentId, null);
    }

    /** Read-only operational preview up to an optional cutoff date; uses Hexagon PeriodRangeResolver + WorkdayEvaluationEngine. */
    @Transactional(readOnly = true)
    public TimesheetDepartmentDraftDTO preview(TimesheetPeriod period, Long departmentId, LocalDate requestedCutoffDate) {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        PeriodWindow window = periodWindowService != null
                ? periodWindowService.resolveDraftWindow(period, requestedCutoffDate)
                : fallbackRangeResolver.resolveDraftWindow(
                        period.getMonth(), period.getYear(), period.getStartDate(), period.getEndDate(),
                        null, requestedCutoffDate, today);
        LocalDate first = window.startDate();
        LocalDate asOf = window.endDate();
        List<UserShiftSchedule> periodSchedules = asOf == null
                ? List.of()
                : scheduleRepository.findByScheduleDateBetween(Date.valueOf(first), Date.valueOf(asOf));
        List<User> allUsers = userRepository.findAll();
        List<EmploymentProfile> allProfiles = employmentProfileRepository.findAll();
        return buildDepartmentDraft(period, departmentId, first, asOf, today,
                periodSchedules, allUsers, allProfiles, null, null, null);
    }

    /**
     * Phiên bản nạp lô 1 lần toàn công ty cho cổng khóa bảng công ({@code lockCompany}):
     * tránh lặp lại các câu SQL {@code schedules / users / profiles / attendances / requests / calendar_exceptions}
     * theo từng phòng ban.
     */
    @Transactional(readOnly = true)
    public List<ClosingBlocker> findClosingBlockersForDepartments(
            TimesheetPeriod period,
            java.util.Collection<Long> departmentIds,
            LocalDate cutoffDate
    ) {
        if (departmentIds == null || departmentIds.isEmpty()) {
            return List.of();
        }
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        PeriodWindow window = periodWindowService != null
                ? periodWindowService.resolveDraftWindow(period, cutoffDate)
                : fallbackRangeResolver.resolveDraftWindow(
                        period.getMonth(), period.getYear(), period.getStartDate(), period.getEndDate(),
                        null, cutoffDate, today);
        LocalDate first = window.startDate();
        LocalDate asOf = window.endDate();
        List<UserShiftSchedule> periodSchedules = asOf == null
                ? List.of()
                : scheduleRepository.findByScheduleDateBetween(Date.valueOf(first), Date.valueOf(asOf));
        List<User> allUsers = userRepository.findAll();
        List<EmploymentProfile> allProfiles = employmentProfileRepository.findAll();
        Set<Long> allCompanyUserIds = new LinkedHashSet<>();
        for (User u : allUsers) {
            if (u != null && u.getId() != null) allCompanyUserIds.add(u.getId());
        }
        for (UserShiftSchedule s : periodSchedules) {
            if (s != null && s.getUser() != null && s.getUser().getId() != null) {
                allCompanyUserIds.add(s.getUser().getId());
            }
        }
        List<Attendance> periodAttendances = (allCompanyUserIds.isEmpty() || asOf == null)
                ? List.of()
                : attendanceRepository.findByDateBetweenAndUserIdIn(
                        Date.valueOf(first), Date.valueOf(asOf), allCompanyUserIds);
        List<EmployeeRequest> periodRequests = (employeeRequestRepository == null || allCompanyUserIds.isEmpty() || asOf == null)
                ? List.of()
                : employeeRequestRepository.findOverlappingPeriod(
                        EnumSet.allOf(EmployeeRequestType.class), Date.valueOf(first), Date.valueOf(asOf));
        EffectiveDayRuleService.PeriodRuleResolver ruleResolver = effectiveDayRuleService != null
                ? effectiveDayRuleService.preloadResolver()
                : null;

        List<ClosingBlocker> blockers = new ArrayList<>();
        for (Long deptId : departmentIds) {
            if (deptId == null) continue;
            TimesheetDepartmentDraftDTO draft = buildDepartmentDraft(
                    period, deptId, first, asOf, today,
                    periodSchedules, allUsers, allProfiles,
                    periodAttendances, periodRequests, ruleResolver);
            collectClosingBlockers(draft, blockers);
        }
        return blockers;
    }

    private TimesheetDepartmentDraftDTO buildDepartmentDraft(
            TimesheetPeriod period,
            Long departmentId,
            LocalDate first,
            LocalDate asOf,
            LocalDate today,
            List<UserShiftSchedule> periodSchedules,
            List<User> allUsers,
            List<EmploymentProfile> allProfiles,
            List<Attendance> preloadedAttendances,
            List<EmployeeRequest> preloadedRequests,
            EffectiveDayRuleService.PeriodRuleResolver preloadedRuleResolver
    ) {
        List<UserShiftSchedule> allSchedules = periodSchedules.stream()
                .filter(schedule -> departmentId.equals(schedule.getDepartment() != null
                        ? schedule.getDepartment().getId() : schedule.getUser().getDepartmentId()))
                .toList();
        Set<Long> userIds = new LinkedHashSet<>();
        allSchedules.forEach(schedule -> userIds.add(schedule.getUser().getId()));
        var departmentUsers = allUsers.stream()
                .filter(user -> departmentId.equals(user.getDepartmentId()))
                .toList();
        departmentUsers.forEach(user -> userIds.add(user.getId()));
        Map<Long, EmploymentProfile> employmentProfiles = allProfiles.stream()
                .filter(profile -> userIds.contains(profile.getUserId()))
                .collect(Collectors.toMap(EmploymentProfile::getUserId, Function.identity(),
                        (firstProfile, ignored) -> firstProfile));
        allSchedules = allSchedules.stream()
                .filter(schedule -> isWithinEmploymentPeriod(schedule.getUser().getId(),
                        schedule.getScheduleDate().toLocalDate(), employmentProfiles))
                .toList();
        Map<Long, String> employeeNames = departmentUsers.stream()
                .collect(Collectors.toMap(user -> user.getId(), user -> user.getFullName(), (firstName, ignored) -> firstName));
        allSchedules.forEach(schedule -> employeeNames.putIfAbsent(
                schedule.getUser().getId(), schedule.getUser().getFullName()));
        Map<Long, User> usersById = new HashMap<>();
        departmentUsers.forEach(user -> usersById.put(user.getId(), user));
        allSchedules.forEach(schedule -> usersById.putIfAbsent(schedule.getUser().getId(), schedule.getUser()));
        Map<EmployeeDateKey, DailyTotals> totalsByEmployeeDate = new TreeMap<>(
                java.util.Comparator.comparing(EmployeeDateKey::date)
                        .thenComparing(EmployeeDateKey::userId));
        if (asOf != null) {
            for (Long userId : userIds) {
                for (LocalDate date = first; !date.isAfter(asOf); date = date.plusDays(1)) {
                    if (!isWithinEmploymentPeriod(userId, date, employmentProfiles)) continue;
                    EmployeeDateKey key = new EmployeeDateKey(userId, date);
                    DailyTotals totals = totalsByEmployeeDate.computeIfAbsent(key, ignored -> new DailyTotals());
                    totals.userId = userId;
                    totals.employeeName = employeeNames.get(userId);
                }
            }
        }
        List<Attendance> rawAttendances = preloadedAttendances != null
                ? preloadedAttendances.stream()
                        .filter(item -> item.getUser() != null && userIds.contains(item.getUser().getId()))
                        .toList()
                : (userIds.isEmpty() || asOf == null ? List.of() : attendanceRepository
                        .findByDateBetweenAndUserIdIn(Date.valueOf(first), Date.valueOf(asOf), userIds));
        List<Attendance> attendanceRows = rawAttendances.stream()
                .filter(item -> item.getUser() != null && item.getDate() != null
                        && isWithinEmploymentPeriod(item.getUser().getId(), item.getDate().toLocalDate(), employmentProfiles))
                .toList();
        List<EmployeeRequest> requests = preloadedRequests != null
                ? preloadedRequests
                : (employeeRequestRepository == null || userIds.isEmpty() || asOf == null
                        ? List.of()
                        : employeeRequestRepository.findOverlappingPeriod(
                                EnumSet.allOf(EmployeeRequestType.class), Date.valueOf(first), Date.valueOf(asOf)));
        EffectiveDayRuleService.PeriodRuleResolver ruleResolver = preloadedRuleResolver != null
                ? preloadedRuleResolver
                : (effectiveDayRuleService != null ? effectiveDayRuleService.preloadResolver() : null);
        Set<ShiftKey> approvedOtKeys = new LinkedHashSet<>();
        if (!requests.isEmpty()) {
            for (EmployeeRequest ot : requests) {
                if (ot.getRequestType() != EmployeeRequestType.OVERTIME) continue;
                if (ot.getStatus() != ApprovalStatus.APPROVED || ot.getUser() == null
                        || !userIds.contains(ot.getUser().getId()) || ot.getStartDate() == null) {
                    continue;
                }
                if (!isWithinEmploymentPeriod(ot.getUser().getId(), ot.getStartDate().toLocalDate(), employmentProfiles)) {
                    continue;
                }
                Long otShiftId = EmployeeRequestPayload.parseLeave(ot.getPayloadJson()).otShiftId();
                if (otShiftId != null) {
                    approvedOtKeys.add(new ShiftKey(ot.getUser().getId(),
                            ot.getStartDate().toLocalDate(), otShiftId));
                }
            }
        }
        Map<EmployeeDateKey, List<Attendance>> attendancesByEmployeeDate = attendanceRows.stream()
                .filter(item -> item.getUser() != null && item.getDate() != null)
                .collect(Collectors.groupingBy(item -> new EmployeeDateKey(
                        item.getUser().getId(), item.getDate().toLocalDate())));
        Map<UserShiftSchedule, EffectiveDayRuleService.EffectiveDayRule> scheduleRules = new java.util.IdentityHashMap<>();
        List<UserShiftSchedule> schedules = allSchedules.stream().filter(schedule -> {
            LocalDate date = schedule.getScheduleDate().toLocalDate();
            EffectiveDayRuleService.EffectiveDayRule rule = ruleResolver != null
                    ? ruleResolver.resolveForSchedule(schedule.getUser(), date, schedule)
                    : effectiveDayRuleService.resolveForSchedule(schedule.getUser(), date, schedule);
            scheduleRules.put(schedule, rule);
            if (rule.isWorkingDay() || rule.countsInNominalWorkdays()) return true;
            EmployeeDateKey dayKey = new EmployeeDateKey(schedule.getUser().getId(), date);
            boolean hasAttendance = !attendancesByEmployeeDate.getOrDefault(dayKey, List.of()).isEmpty();
            boolean hasApprovedOvertime = approvedOtKeys.stream().anyMatch(ot ->
                    ot.userId().equals(schedule.getUser().getId()) && ot.date().equals(date));
            return hasAttendance || hasApprovedOvertime;
        }).toList();
        // Chỉ đưa ca thực sự có công chuẩn/đi làm vào scheduledKeys; ca ngày lễ/nghỉ hoán đổi (DayOff)
        // không nằm trong scheduledKeys để vòng approvedOtKeys bên dưới ghi nhận đúng giờ OT đã duyệt.
        Set<ShiftKey> scheduledKeys = schedules.stream()
                .filter(schedule -> {
                    EffectiveDayRuleService.EffectiveDayRule rule = scheduleRules.get(schedule);
                    if (rule == null) {
                        rule = ruleResolver != null
                                ? ruleResolver.resolveForSchedule(schedule.getUser(), schedule.getScheduleDate().toLocalDate(), schedule)
                                : effectiveDayRuleService.resolveForSchedule(schedule.getUser(), schedule.getScheduleDate().toLocalDate(), schedule);
                    }
                    return rule.isWorkingDay() || rule.countsInNominalWorkdays();
                })
                .map(schedule -> new ShiftKey(schedule.getUser().getId(),
                        schedule.getScheduleDate().toLocalDate(), schedule.getShift().getId()))
                .collect(Collectors.toSet());
        Map<EmployeeDateKey, List<UserShiftSchedule>> schedulesByEmployeeDate = schedules.stream()
                .collect(Collectors.groupingBy(schedule -> new EmployeeDateKey(
                        schedule.getUser().getId(), schedule.getScheduleDate().toLocalDate())));
        Set<EmployeeDateKey> approvedLeaveDates = new LinkedHashSet<>();
        Map<EmployeeDateKey, String> approvedLeavePayTypeByDate = new HashMap<>();
        for (EmployeeRequest request : requests) {
            if (request.getRequestType() == EmployeeRequestType.LEAVE
                    && request.getStatus() == ApprovalStatus.APPROVED
                    && request.getUser() != null && request.getDays() != null) {
                request.getDays().stream()
                        .filter(day -> day.getLeaveDate() != null && Boolean.TRUE.equals(day.getCountsAgainstPeriod()))
                        .forEach(day -> {
                            EmployeeDateKey key = new EmployeeDateKey(request.getUser().getId(), day.getLeaveDate());
                            approvedLeaveDates.add(key);
                            if (day.getPayType() != null) {
                                approvedLeavePayTypeByDate.putIfAbsent(key, day.getPayType());
                            }
                        });
            }
        }
        Map<ShiftKey, Attendance> attendance = attendanceRows.stream()
                .filter(item -> item.getShift() != null)
                .collect(Collectors.toMap(item -> new ShiftKey(item.getUser().getId(),
                        item.getDate().toLocalDate(), item.getShift().getId()), Function.identity(),
                        (firstMatch, ignored) -> firstMatch));

        Set<Long> extraOtShiftIds = approvedOtKeys.stream()
                .filter(otKey -> !scheduledKeys.contains(otKey) && (asOf == null || !otKey.date().isAfter(asOf)))
                .map(ShiftKey::shiftId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> otShiftNames = new HashMap<>();
        if (!extraOtShiftIds.isEmpty() && shiftRepository != null) {
            shiftRepository.findAllById(extraOtShiftIds).forEach(shiftItem -> {
                if (shiftItem != null && shiftItem.getId() != null) {
                    otShiftNames.put(shiftItem.getId(), shiftItem.getShiftName());
                }
            });
        }
        BigDecimal zeroHours = hours(0);

        for (UserShiftSchedule schedule : schedules) {
            LocalDate date = schedule.getScheduleDate().toLocalDate();
            var user = schedule.getUser();
            DailyTotals daily = totalsByEmployeeDate.computeIfAbsent(
                    new EmployeeDateKey(user.getId(), date), ignored -> {
                        DailyTotals totals = new DailyTotals();
                        totals.userId = user.getId();
                        totals.employeeName = user.getFullName();
                        return totals;
            });
            Shift shift = schedule.getShift();
            Long shiftId = shift != null ? shift.getId() : null;
            String shiftName = shift != null && shift.getShiftName() != null && !shift.getShiftName().isBlank()
                    ? shift.getShiftName() : "Ca làm việc";
            EffectiveDayRuleService.EffectiveDayRule rule = scheduleRules.get(schedule);
            if (rule == null) {
                rule = ruleResolver != null
                        ? ruleResolver.resolveForSchedule(user, date, schedule)
                        : effectiveDayRuleService.resolveForSchedule(user, date, schedule);
            }
            if (!rule.countsInNominalWorkdays()) {
                // Ngày nghỉ lễ / nghỉ hoán đổi: không tính công chuẩn; OT (nếu có) được xử lý ở vòng approvedOtKeys
                continue;
            }
            if (!rule.isWorkingDay()) {
                String leavePayTypeForDay = approvedLeavePayTypeByDate.get(new EmployeeDateKey(user.getId(), date));
                EffectiveDayRuleService.ShiftEvaluation stopEval = effectiveDayRuleService.evaluateShift(
                        date, shift, rule, null, null, false, leavePayTypeForDay, null, null);
                daily.scheduledShifts++;
                daily.scheduledMinutes += stopEval.standardMinutes();
                if ("PAID_LEAVE".equals(stopEval.outcomeStatus()) || "PAID_PERSONAL_LEAVE".equals(stopEval.outcomeStatus())) {
                    daily.approvedLeaveShifts++;
                    daily.recordedMinutes += stopEval.paidMinutes();
                    daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                            shiftId, shiftName, "MAIN", "APPROVED_LEAVE",
                            null, null, hours(stopEval.standardMinutes()), hours(stopEval.paidMinutes()), zeroHours, stopEval.draftNote()));
                } else {
                    daily.recordedShifts++;
                    daily.recordedMinutes += stopEval.paidMinutes();
                    daily.notes.add(stopEval.draftNote());
                    daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                            shiftId, shiftName, "MAIN", "EXCUSED_STOP_WORK",
                            null, null, hours(stopEval.standardMinutes()), hours(stopEval.paidMinutes()), zeroHours, stopEval.draftNote()));
                }
                continue;
            }
            long plannedMins = rule.baseMinutes();
            BigDecimal schedHours = hours(plannedMins);

            daily.scheduledShifts++;
            daily.scheduledMinutes += plannedMins;
            Attendance item = attendance.get(new ShiftKey(schedule.getUser().getId(), date,
                    schedule.getShift().getId()));
            boolean approvedLeaveForDate = approvedLeaveDates.contains(new EmployeeDateKey(user.getId(), date));
            WorkdayOutcome outcome = workdayEvaluationEngine.evaluate(new WorkdayFact(
                    user.getId(),
                    date,
                    shiftId,
                    shiftName,
                    item != null ? item.getId() : null,
                    item != null ? item.getStatus() : null,
                    item != null && item.getCheckInTime() != null ? item.getCheckInTime().toLocalDateTime() : null,
                    item != null && item.getCheckOutTime() != null ? item.getCheckOutTime().toLocalDateTime() : null,
                    item != null ? item.getWorkedMinutes() : null,
                    item != null ? item.getOvertimeMinutes() : null,
                    approvedLeaveForDate,
                    rule.isWorkingDay(),
                    rule.countsInNominalWorkdays(),
                    today
            ));
            String actionCode = outcome.resolutionAction() != null ? outcome.resolutionAction().name() : null;
            Long attendanceId = item != null ? item.getId() : null;

            if ("APPROVED_LEAVE".equals(outcome.shiftStatus())) {
                daily.approvedLeaveShifts++;
                daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                        shiftId, shiftName, "MAIN", "APPROVED_LEAVE",
                        null, null, schedHours, zeroHours, zeroHours, outcome.note(), attendanceId, null));
                continue;
            }
            if ("CONFLICT".equals(outcome.shiftStatus())) {
                daily.unresolvedShifts++;
                daily.notes.add(outcome.note());
                daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                        shiftId, shiftName, "MAIN", "CONFLICT",
                        formatTime(item.getCheckInTime()), formatTime(item.getCheckOutTime()),
                        schedHours, zeroHours, zeroHours, outcome.note(), attendanceId, null));
                continue;
            }
            if ("ABSENT".equals(outcome.shiftStatus())) {
                daily.absentShifts++;
                daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                        shiftId, shiftName, "MAIN", "ABSENT",
                        null, null, schedHours, zeroHours, zeroHours, outcome.note(), attendanceId, null));
                continue;
            }
            if ("UNRESOLVED".equals(outcome.shiftStatus())) {
                daily.unresolvedShifts++;
                daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                        shiftId, shiftName, "MAIN", "UNRESOLVED",
                        item != null ? formatTime(item.getCheckInTime()) : null,
                        item != null ? formatTime(item.getCheckOutTime()) : null,
                        schedHours, zeroHours, zeroHours, outcome.note(), attendanceId, actionCode));
                continue;
            }
            int otMins = Math.max(0, item.getOvertimeMinutes() == null ? 0 : item.getOvertimeMinutes());
            daily.recordedShifts++;
            EffectiveDayRuleService.ShiftEvaluation eval = effectiveDayRuleService.evaluateShift(
                    date, shift, rule,
                    item.getCheckInTime() != null ? item.getCheckInTime().toLocalDateTime() : null,
                    item.getCheckOutTime() != null ? item.getCheckOutTime().toLocalDateTime() : null,
                    false, null, null, null);
            long effectivePaidMins = (item.getCheckInTime() != null && item.getCheckOutTime() != null)
                    ? eval.paidMinutes()
                    : effectiveDayRuleService.calculatePaidMinutes(rule, Math.max(0, item.getWorkedMinutes() - otMins));
            if (rule.exceptionId() != null && rule.excusedMinutes() > 0) {
                daily.notes.add(effectiveDayRuleService.buildAdjustedWindowNote(rule));
            }
            daily.recordedMinutes += effectivePaidMins;
            daily.overtimeMinutes += otMins;
            daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                    shiftId, shiftName, "MAIN", "RECORDED",
                    formatTime(item.getCheckInTime()), formatTime(item.getCheckOutTime()),
                    schedHours, hours(effectivePaidMins), hours(otMins), eval.draftNote(), attendanceId, null));
        }
        for (ShiftKey otKey : approvedOtKeys) {
            if (scheduledKeys.contains(otKey) || asOf == null || otKey.date().isAfter(asOf)) continue;
            Attendance otItem = attendance.get(otKey);
            DailyTotals daily = totalsByEmployeeDate.computeIfAbsent(
                    new EmployeeDateKey(otKey.userId(), otKey.date()), ignored -> {
                        DailyTotals totals = new DailyTotals();
                        totals.userId = otKey.userId();
                        totals.employeeName = otItem != null && otItem.getUser() != null
                                ? otItem.getUser().getFullName() : employeeNames.get(otKey.userId());
                        return totals;
                    });
            String otShiftName = resolveOtShiftName(otKey.shiftId(), otItem, otShiftNames);
            if (otItem != null && otItem.getCheckOutTime() != null
                    && otItem.getWorkedMinutes() != null && otItem.getWorkedMinutes() >= 0
                    && otItem.getStatus() != AttendanceStatus.PENDING_REMOTE
                    && otItem.getStatus() != AttendanceStatus.PENDING_REMOTE_CHECKOUT
                    && otItem.getStatus() != AttendanceStatus.REJECTED
                    && otItem.getStatus() != AttendanceStatus.FORGOT_CHECKOUT) {
                int otMins = Math.max(0, otItem.getOvertimeMinutes() == null ? 0 : otItem.getOvertimeMinutes());
                daily.overtimeMinutes += otMins;
                daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                        otKey.shiftId(), otShiftName, "OVERTIME", "RECORDED",
                        formatTime(otItem.getCheckInTime()), formatTime(otItem.getCheckOutTime()),
                        zeroHours, zeroHours, hours(otMins), "Đơn OT đã duyệt"));
            } else if (otItem != null) {
                WorkdayOutcome otOutcome = workdayEvaluationEngine.evaluate(new WorkdayFact(
                        otKey.userId(), otKey.date(), otKey.shiftId(), otShiftName,
                        otItem.getId(), otItem.getStatus(),
                        otItem.getCheckInTime() != null ? otItem.getCheckInTime().toLocalDateTime() : null,
                        otItem.getCheckOutTime() != null ? otItem.getCheckOutTime().toLocalDateTime() : null,
                        otItem.getWorkedMinutes(), otItem.getOvertimeMinutes(),
                        false, true, false, today
                ));
                daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                        otKey.shiftId(), otShiftName, "OVERTIME", "UNRESOLVED",
                        formatTime(otItem.getCheckInTime()), formatTime(otItem.getCheckOutTime()),
                        zeroHours, zeroHours, zeroHours, otUnresolvedReason(otItem),
                        otItem.getId(),
                        otOutcome.resolutionAction() != null ? otOutcome.resolutionAction().name() : null));
            } else {
                daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                        otKey.shiftId(), otShiftName, "OVERTIME", "APPROVED_NOT_RECORDED",
                        null, null, zeroHours, zeroHours, zeroHours, "Đơn OT đã duyệt (chưa chấm công)"));
            }
        }

        attendanceRows.stream()
                .filter(item -> departmentId.equals(item.getUser().getDepartmentId()))
                .filter(item -> {
                    if (item.getShift() == null || item.getDate() == null) return true;
                    ShiftKey key = new ShiftKey(item.getUser().getId(), item.getDate().toLocalDate(), item.getShift().getId());
                    return !scheduledKeys.contains(key) && !approvedOtKeys.contains(key);
                })
                .forEach(item -> {
                    var user = item.getUser();
                    totalsByEmployeeDate.computeIfAbsent(
                            new EmployeeDateKey(user.getId(), item.getDate().toLocalDate()), ignored -> {
                                DailyTotals totals = new DailyTotals();
                                totals.userId = user.getId();
                                totals.employeeName = user.getFullName();
                                return totals;
                    });
                    DailyTotals daily = totalsByEmployeeDate.get(new EmployeeDateKey(user.getId(), item.getDate().toLocalDate()));
                    daily.unmatchedAttendances++;
                    Shift shift = item.getShift();
                    Long shiftId = shift != null ? shift.getId() : null;
                    String shiftName = shift != null && shift.getShiftName() != null && !shift.getShiftName().isBlank()
                            ? shift.getShiftName() : "Chưa gán ca";
                    daily.shifts.add(new TimesheetDepartmentDraftDTO.ShiftDetail(
                            shiftId, shiftName, "UNMATCHED", "UNMATCHED",
                            formatTime(item.getCheckInTime()), formatTime(item.getCheckOutTime()),
                            zeroHours, zeroHours, zeroHours, "Chấm công không khớp lịch ca"));
                });

        Map<EmployeeDateKey, List<EmployeeRequest>> requestsByEmployeeDate = new java.util.HashMap<>();
        if (asOf != null) {
            for (EmployeeRequest request : requests) {
                if (request.getStartDate() == null || request.getEndDate() == null) continue;
                Set<Long> affectedUsers = new LinkedHashSet<>();
                if (request.getUser() != null && userIds.contains(request.getUser().getId())) {
                    affectedUsers.add(request.getUser().getId());
                }
                if (request.getRequestType() == EmployeeRequestType.SHIFT_CHANGE) {
                    Long targetId = EmployeeRequestPayload.parseShiftChange(request.getPayloadJson()).targetUserId();
                    if (targetId != null && userIds.contains(targetId)) affectedUsers.add(targetId);
                }
                if (affectedUsers.isEmpty()) continue;
                LocalDate requestStart = request.getStartDate().toLocalDate().isBefore(first)
                        ? first : request.getStartDate().toLocalDate();
                LocalDate requestEnd = request.getEndDate().toLocalDate().isAfter(asOf)
                        ? asOf : request.getEndDate().toLocalDate();
                Set<LocalDate> affectedDates = new LinkedHashSet<>();
                if (request.getRequestType() == EmployeeRequestType.LEAVE && request.getDays() != null) {
                    request.getDays().stream().map(day -> day.getLeaveDate())
                            .filter(date -> date != null && !date.isBefore(requestStart) && !date.isAfter(requestEnd))
                            .forEach(affectedDates::add);
                }
                if (affectedDates.isEmpty()) {
                    for (LocalDate date = requestStart; !date.isAfter(requestEnd); date = date.plusDays(1)) {
                        affectedDates.add(date);
                    }
                }
                for (Long userId : affectedUsers) {
                    for (LocalDate date : affectedDates) {
                        if (!isWithinEmploymentPeriod(userId, date, employmentProfiles)) continue;
                        EmployeeDateKey key = new EmployeeDateKey(userId, date);
                        if (totalsByEmployeeDate.containsKey(key)) {
                            requestsByEmployeeDate.computeIfAbsent(key, ignored -> new ArrayList<>()).add(request);
                        }
                    }
                }
            }
        }
        List<CalendarException> calendarExceptions = ruleResolver != null
                ? ruleResolver.allExceptions()
                : calendarExceptionRepository.findAllByOrderByStartDateAsc();

        List<TimesheetDepartmentDraftDTO.DailyLine> dailyLines = new ArrayList<>();
        totalsByEmployeeDate.forEach((key, daily) -> {
            addExplanations(daily, key, usersById.get(key.userId()), schedulesByEmployeeDate.getOrDefault(key, List.of()),
                    attendancesByEmployeeDate.getOrDefault(key, List.of()),
                    requestsByEmployeeDate.getOrDefault(key, List.of()), calendarExceptions);
            dailyLines.add(new TimesheetDepartmentDraftDTO.DailyLine(
                    daily.userId, daily.employeeName, key.date(), daily.scheduledShifts, daily.recordedShifts, daily.approvedLeaveShifts,
                    daily.absentShifts, daily.unresolvedShifts, daily.unmatchedAttendances,
                    hours(daily.scheduledMinutes), hours(daily.recordedMinutes), hours(daily.overtimeMinutes),
                    List.copyOf(daily.notes), List.copyOf(daily.shifts)));
        });
        long scheduledShifts = dailyLines.stream().mapToLong(TimesheetDepartmentDraftDTO.DailyLine::scheduledShifts).sum();
        long recordedShifts = dailyLines.stream().mapToLong(TimesheetDepartmentDraftDTO.DailyLine::recordedShifts).sum();
        long approvedLeaveShifts = dailyLines.stream().mapToLong(TimesheetDepartmentDraftDTO.DailyLine::approvedLeaveShifts).sum();
        long absentShifts = dailyLines.stream().mapToLong(TimesheetDepartmentDraftDTO.DailyLine::absentShifts).sum();
        long unresolvedShifts = dailyLines.stream().mapToLong(TimesheetDepartmentDraftDTO.DailyLine::unresolvedShifts).sum();
        long unmatchedAttendances = dailyLines.stream().mapToLong(TimesheetDepartmentDraftDTO.DailyLine::unmatchedAttendances).sum();
        long scheduledMinutes = totalsByEmployeeDate.values().stream().mapToLong(daily -> daily.scheduledMinutes).sum();
        long recordedMinutes = totalsByEmployeeDate.values().stream().mapToLong(daily -> daily.recordedMinutes).sum();
        long overtimeMinutes = totalsByEmployeeDate.values().stream().mapToLong(daily -> daily.overtimeMinutes).sum();
        return new TimesheetDepartmentDraftDTO(period.getId(), period.getCurrentRevision(), departmentId,
                first, asOf, false, scheduledShifts, recordedShifts, approvedLeaveShifts, absentShifts,
                unresolvedShifts, unmatchedAttendances, hours(scheduledMinutes), hours(recordedMinutes),
                hours(overtimeMinutes), dailyLines);
    }

    /**
     * Thu thập toàn bộ ca chưa hoàn tất / xung đột của 1 phòng ban trong khoảng [startDate, cutoffDate]
     * để dùng chung cho cả Cổng Xác nhận phòng ban và Cổng Khóa bảng công (PeriodClosingGate).
     */
    @Transactional(readOnly = true)
    public List<ClosingBlocker> findClosingBlockers(TimesheetPeriod period, Long departmentId, LocalDate cutoffDate) {
        TimesheetDepartmentDraftDTO draft = preview(period, departmentId, cutoffDate);
        List<ClosingBlocker> blockers = new ArrayList<>();
        collectClosingBlockers(draft, blockers);
        return blockers;
    }

    private void collectClosingBlockers(TimesheetDepartmentDraftDTO draft, List<ClosingBlocker> blockers) {
        if (draft == null || draft.dailyLines() == null) {
            return;
        }
        for (TimesheetDepartmentDraftDTO.DailyLine line : draft.dailyLines()) {
            if (line.shifts() == null) continue;
            for (TimesheetDepartmentDraftDTO.ShiftDetail shift : line.shifts()) {
                if ("UNRESOLVED".equals(shift.status()) || "CONFLICT".equals(shift.status())) {
                    WorkdayResolutionAction action = null;
                    if (shift.resolutionAction() != null) {
                        try {
                            action = WorkdayResolutionAction.valueOf(shift.resolutionAction());
                        } catch (IllegalArgumentException ignored) {
                            action = null;
                        }
                    }
                    blockers.add(new ClosingBlocker(
                            line.userId(),
                            line.employeeName(),
                            line.workDate(),
                            shift.shiftId(),
                            shift.note(),
                            action
                    ));
                }
            }
        }
    }

    private boolean isWithinEmploymentPeriod(Long userId, LocalDate date,
                                             Map<Long, EmploymentProfile> employmentProfiles) {
        EmploymentProfile profile = employmentProfiles.get(userId);
        if (profile == null || profile.getStartDate() == null || date == null) return true;
        return !date.isBefore(profile.getStartDate())
                && (profile.getEndDate() == null || !date.isAfter(profile.getEndDate()));
    }

    private void addExplanations(DailyTotals daily, EmployeeDateKey key, User user,
                                 List<UserShiftSchedule> schedules, List<Attendance> attendances,
                                 List<EmployeeRequest> requests, List<CalendarException> exceptions) {
        LocalDate date = key.date();
        Long branchId = (user != null && user.getBranch() != null) ? user.getBranch().getId() : null;
        Long userDepartmentId = user != null ? user.getDepartmentId() : null;
        List<CalendarException> activeExceptions = exceptions.stream()
                .filter(item -> item.matchesDate(date)
                        && (effectiveDayRuleService == null || item.matchesScope(branchId, userDepartmentId, null)))
                .toList();
        activeExceptions.forEach(item -> {
            if (Boolean.FALSE.equals(item.getIsWorkingDay()) && Boolean.TRUE.equals(item.getCountsInNominalWorkdays())) {
                daily.notes.add(buildStopWorkNote(item.getTitle(), item.getExcusePayRate()));
            } else if (Boolean.TRUE.equals(item.getIsWorkingDay())
                    && (item.getOverrideStartTime() != null || item.getOverrideEndTime() != null)) {
                String range = (item.getOverrideStartTime() != null ? item.getOverrideStartTime().format(TIME_FORMATTER) : "..")
                        + "-" + (item.getOverrideEndTime() != null ? item.getOverrideEndTime().format(TIME_FORMATTER) : "..");
                daily.notes.add("Điều chỉnh khung giờ (" + range + ")");
            } else if (item.isPublicHoliday()) daily.notes.add("Nghỉ lễ");
            else if (item.isCompensatoryOff()) daily.notes.add("Nghỉ hoán đổi");
            else if (item.isCompensatoryWorkday()) daily.notes.add("Ngày làm bù");
        });
        schedules.stream().filter(schedule -> schedule.getNote() != null
                        && schedule.getNote().toLowerCase(java.util.Locale.ROOT).contains("đổi ca"))
                .findAny().ifPresent(ignored -> daily.notes.add("Đổi ca"));

        requests.stream().distinct().forEach(request -> {
            if (request.getStatus() == ApprovalStatus.CANCELLED) return;
            String kind = switch (request.getRequestType()) {
                case LEAVE -> "đơn xin nghỉ";
                case OVERTIME -> "đơn OT";
                case SHIFT_CHANGE -> "đơn đổi ca";
                case ATTENDANCE_CORRECTION -> "đơn điều chỉnh công";
                case LATE_INTAKE -> "hồ sơ bổ sung công";
            };
            String note = request.getStatus() == ApprovalStatus.APPROVED ? "Có " + kind
                    : request.getStatus() == ApprovalStatus.PENDING ? "Có " + kind + " chờ duyệt"
                    : request.getStatus() == ApprovalStatus.EXPIRED ? "Có " + kind + " đã hết hạn"
                    : "Có " + kind + " bị từ chối";
            daily.notes.add(note);
        });

        if (attendances.stream().anyMatch(item -> item.getStatus() == AttendanceStatus.PENDING_REMOTE)) {
            daily.notes.add("Chấm công từ xa chờ duyệt");
        }
        if (attendances.stream().anyMatch(item -> item.getStatus() == AttendanceStatus.PENDING_REMOTE_CHECKOUT)) {
            daily.notes.add("Check-out từ xa chờ duyệt");
        }
        if (attendances.stream().anyMatch(item -> item.getStatus() == AttendanceStatus.FORGOT_CHECKOUT
                || (item.getCheckInTime() != null && item.getCheckOutTime() == null))) {
            daily.notes.add("Thiếu giờ ra");
        }
        if (daily.unmatchedAttendances > 0) daily.notes.add("Chấm công lệch ca");
    }

        private long plannedMinutes(Shift shift) {
                if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null)
                        return 0;
                long duration = Duration.between(shift.getStartTime(), shift.getEndTime()).toMinutes();
                if (duration <= 0)
                        duration += 24 * 60;
                long breakMinutes = shift.getBreakDurationMinutes() == null ? 0 : shift.getBreakDurationMinutes();
                if (shift.getBreakStartTime() != null && shift.getBreakEndTime() != null) {
                        breakMinutes = Duration.between(shift.getBreakStartTime(), shift.getBreakEndTime()).toMinutes();
                        if (breakMinutes < 0)
                                breakMinutes += 24 * 60;
                }
                return Math.max(0, duration - breakMinutes);
        }

        private BigDecimal hours(long minutes) {
                return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        }

        private String formatTime(Timestamp timestamp) {
                if (timestamp == null) return null;
                return timestamp.toLocalDateTime().toLocalTime().format(TIME_FORMATTER);
        }

        private String resolveOtShiftName(Long shiftId, Attendance otItem, Map<Long, String> otShiftNames) {
                if (otItem != null && otItem.getShift() != null
                        && otItem.getShift().getShiftName() != null
                        && !otItem.getShift().getShiftName().isBlank()) {
                        return otItem.getShift().getShiftName();
                }
                if (shiftId != null) {
                        String cached = otShiftNames.get(shiftId);
                        if (cached != null && !cached.isBlank()) {
                                return cached;
                        }
                }
                return "Ca tăng ca";
        }

        private String unresolvedReason(Attendance item) {
                if (item.getStatus() == AttendanceStatus.PENDING_REMOTE) return "Chấm công từ xa chờ duyệt";
                if (item.getStatus() == AttendanceStatus.PENDING_REMOTE_CHECKOUT) return "Check-out từ xa chờ duyệt";
                if (item.getStatus() == AttendanceStatus.REJECTED) return "Chấm công từ xa bị từ chối";
                if (item.getStatus() == AttendanceStatus.FORGOT_CHECKOUT
                        || (item.getCheckInTime() != null && item.getCheckOutTime() == null)) {
                        return "Thiếu giờ ra";
                }
                return "Chưa hoàn tất chấm công";
        }

        private String otUnresolvedReason(Attendance item) {
                if (item.getStatus() == AttendanceStatus.PENDING_REMOTE) return "OT từ xa chờ duyệt";
                if (item.getStatus() == AttendanceStatus.PENDING_REMOTE_CHECKOUT) return "Check-out OT từ xa chờ duyệt";
                if (item.getStatus() == AttendanceStatus.REJECTED) return "OT từ xa bị từ chối";
                if (item.getStatus() == AttendanceStatus.FORGOT_CHECKOUT
                        || (item.getCheckInTime() != null && item.getCheckOutTime() == null)) {
                        return "Đơn OT đã duyệt — thiếu giờ ra";
                }
                return "Đơn OT chưa hoàn tất";
        }

        public int resolveNominalWorkdays(User user, int month, int year) {
                return effectiveDayRuleService.countNominalWorkdaysInMonth(user, month, year);
        }

        private String buildStopWorkNote(String title, BigDecimal excusePayRate) {
                int percent = excusePayRate == null ? 100
                        : excusePayRate.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).intValue();
                String base = "Nghỉ ngừng việc (hưởng " + percent + "%)";
                return (title != null && !title.isBlank()) ? base + " - " + title : base;
        }
}
