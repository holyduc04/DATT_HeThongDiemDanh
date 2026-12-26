package com.attendance.module.attendance.service;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceLog;
import com.attendance.module.attendance.model.TimesheetDailyLine;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetDailyLineRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.OvertimePolicyService;
import com.attendance.module.leave.service.OvertimeSnapshotService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;

import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.MonthDay;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds a payroll source exclusively from dated, identifiable operational records. */
@Service
@RequiredArgsConstructor
public class DailyTimesheetSnapshotService {
    private final EmploymentProfileRepository employmentProfileRepository;
    private final ContractSalaryVersionRepository salaryVersionRepository;
    private final UserRepository userRepository;
    private final UserShiftScheduleRepository scheduleRepository;
    private final AttendanceRepository attendanceRepository;
    private final EmployeeRequestRepository employeeRequestRepository;
    private final CalendarExceptionRepository calendarExceptionRepository;
    private final WorkingDayService workingDayService;
    private final AttendanceService attendanceService;
    private final OvertimePolicyService overtimePolicyService;
    private final OvertimeSnapshotService overtimeSnapshotService;
    private final EffectiveDayRuleService effectiveDayRuleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.schedule.repository.ShiftRepository shiftRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AttendanceLogRepository attendanceLogRepository;

    private final TimesheetDailyLineRepository dailyRepository;
    private final TimesheetLineRepository lineRepository;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional
    public void snapshot(Long periodId, int revisionNumber, int month, int year) {
        YearMonth period = YearMonth.of(year, month);
        snapshot(periodId, revisionNumber, period.atDay(1), period.atEndOfMonth());
    }

    @Transactional
    public void snapshot(Long periodId, int revisionNumber, LocalDate first, LocalDate last) {
        if (first == null || last == null || last.isBefore(first)) {
            throw invalid("Khoảng ngày chốt công không hợp lệ");
        }
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        if (last.isAfter(today)) {
            throw invalid("Không thể chốt công cho ngày tương lai (" + last + ")");
        }
        if (!dailyRepository.findByPeriodIdAndRevisionNumber(periodId, revisionNumber).isEmpty()
                || !lineRepository.findByPeriodIdAndRevisionNumber(periodId, revisionNumber).isEmpty()) {
            throw invalid("Bản chụp bảng công của phiên bản này đã tồn tại");
        }

        List<UserShiftSchedule> schedules = scheduleRepository.findByScheduleDateBetween(Date.valueOf(first), Date.valueOf(last));
        List<Attendance> overtimeSourceAttendances = attendanceRepository.findByDateBetweenOrderByDateAsc(
                Date.valueOf(first.minusDays(1)), Date.valueOf(last));
        List<Attendance> attendances = overtimeSourceAttendances.stream()
                .filter(a -> !a.getDate().toLocalDate().isBefore(first)).toList();
        List<EmployeeRequest> leaves = employeeRequestRepository.findOverlappingPeriod(
                List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME),
                Date.valueOf(first.minusDays(1)), Date.valueOf(last));
        Map<Long, List<Long>> approvedCorrectionsByAttendance = employeeRequestRepository
                .findByRequestTypeAndStatusAndStartDateBetween(
                        EmployeeRequestType.ATTENDANCE_CORRECTION, ApprovalStatus.APPROVED, Date.valueOf(first), Date.valueOf(last))
                .stream().filter(c -> c.getAttendance() != null)
                .collect(Collectors.groupingBy(c -> c.getAttendance().getId(),
                        Collectors.mapping(EmployeeRequest::getId, Collectors.toList())));
        List<OvertimeSnapshotService.Slice> overtimeSlices = overtimeSnapshotService.capture(
                first, last, overtimeSourceAttendances, leaves);
        Map<Long, EmploymentProfile> profiles = employmentProfileRepository.findAll().stream()
                .collect(Collectors.toMap(EmploymentProfile::getUserId, Function.identity()));
        Map<Long, User> users = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        // Mốc loại nhân sự mới của tháng sau: min(last, ngày cuối tháng của kỳ công)
        LocalDate hireCutoff = last;
        if (periodId != null && jdbc != null) {
            try {
                List<LocalDate> monthEnds = jdbc.query(
                        "SELECT month, year FROM timesheet_periods WHERE id = ?",
                        (rs, rn) -> YearMonth.of(rs.getInt("year"), rs.getInt("month")).atEndOfMonth(),
                        periodId);
                if (!monthEnds.isEmpty() && monthEnds.get(0) != null && monthEnds.get(0).isBefore(hireCutoff)) {
                    hireCutoff = monthEnds.get(0);
                }
            } catch (Exception ignored) { }
        }
        final LocalDate effectiveHireCutoff = hireCutoff;

        Set<Long> candidates = new TreeSet<>();
        // Every employment interval overlapping this period must be reconciled, even if no
        // salary decision, schedule or attendance has been entered yet.
        profiles.values().stream()
                .filter(p -> p.getStartDate() != null && !p.getStartDate().isAfter(effectiveHireCutoff)
                        && (p.getEndDate() == null || !p.getEndDate().isBefore(first)))
                .map(EmploymentProfile::getUserId).forEach(candidates::add);
        salaryVersionRepository.findAll().stream()
                .filter(v -> (v.getStatus() == ContractSalaryVersionStatus.ACTIVE
                        || v.getStatus() == ContractSalaryVersionStatus.SUPERSEDED)
                        && v.getEffectiveDate() != null && !v.getEffectiveDate().isAfter(effectiveHireCutoff))
                .map(ContractSalaryVersion::getUserId).forEach(candidates::add);
        schedules.stream().map(s -> s.getUser().getId()).forEach(candidates::add);
        attendances.stream().map(a -> a.getUser().getId()).forEach(candidates::add);
        overtimeSlices.stream().map(OvertimeSnapshotService.Slice::userId).forEach(candidates::add);
        leaves.stream().filter(l -> l.getStatus() == ApprovalStatus.APPROVED && !isOvertime(l))
                .map(l -> l.getUser().getId()).forEach(candidates::add);

        // Chặn tuyệt đối nhân sự mới vào làm sau effectiveHireCutoff (vd vào tháng sau dù ngày chốt kỳ vắt sang tháng sau)
        // hoặc đã nghỉ việc trước ngày bắt đầu kỳ công (kể cả nếu có lịch phân ca tự động).
        candidates.removeIf(uid -> {
            EmploymentProfile p = profiles.get(uid);
            if (p == null || p.getStartDate() == null) return false;
            return p.getStartDate().isAfter(effectiveHireCutoff)
                    || (p.getEndDate() != null && p.getEndDate().isBefore(first));
        });

        Map<Long, List<UserShiftSchedule>> schedulesByUser = schedules.stream()
                .collect(Collectors.groupingBy(s -> s.getUser().getId()));
        Map<Long, List<Attendance>> attendanceByUser = attendances.stream()
                .collect(Collectors.groupingBy(a -> a.getUser().getId()));
        Map<Long, List<EmployeeRequest>> leaveByUser = leaves.stream()
                .collect(Collectors.groupingBy(l -> l.getUser().getId()));
        Map<Long, List<OvertimeSnapshotService.Slice>> overtimeByUser = overtimeSlices.stream()
                .collect(Collectors.groupingBy(OvertimeSnapshotService.Slice::userId));
        EffectiveDayRuleService.PeriodRuleResolver ruleResolver = effectiveDayRuleService.preloadResolver();
        Map<Long, List<AttendanceLog>> logsByAttendanceId = preloadAttendanceLogs(overtimeSourceAttendances);
        List<Object[]> attendanceInputBatch = new ArrayList<>();

        List<TimesheetDailyLine> daily = new ArrayList<>();
        List<TimesheetLine> monthly = new ArrayList<>();
        for (Long userId : candidates) {
            EmploymentProfile profile = profiles.get(userId);
            User user = users.get(userId);
            if (profile == null || profile.getStartDate() == null || user == null) {
                throw invalid("Thiếu hồ sơ việc làm và ngày bắt đầu cho nhân viên #" + userId);
            }
            if (profile.getEmploymentStatus() == EmploymentStatus.SUSPENDED
                    || (profile.getEmploymentStatus() == EmploymentStatus.TERMINATED && profile.getEndDate() == null)) {
                throw invalid("Chưa xác định khoảng ngày làm việc của nhân viên #" + userId);
            }
            int userNominalWorkdays = ruleResolver != null
                    ? ruleResolver.countNominalWorkdaysInRange(user, first, last)
                    : effectiveDayRuleService.countNominalWorkdaysInRange(user, first, last);
            if (userNominalWorkdays == 0) {
                throw invalid("Kỳ công không có ngày làm việc tiêu chuẩn");
            }
            List<UserShiftSchedule> userSchedules = schedulesByUser.getOrDefault(userId, List.of());
            List<Attendance> userAttendances = attendanceByUser.getOrDefault(userId, List.of());
            // Overnight OT on the first day may use an attendance anchored in the
            // previous month. Capture it in both revisions before comparing OT.
            collectAttendanceInputs(periodId, revisionNumber, userId, overtimeSourceAttendances.stream()
                    .filter(a -> a.getUser().getId().equals(userId)
                            && a.getDate().toLocalDate().equals(first.minusDays(1))).toList(),
                    logsByAttendanceId, attendanceInputBatch);
            List<EmployeeRequest> userLeaves = leaveByUser.getOrDefault(userId, List.of());
            List<OvertimeSnapshotService.Slice> userOvertime = overtimeByUser.getOrDefault(userId, List.of());
            if (userOvertime.stream().anyMatch(slice -> slice.workDate().isBefore(profile.getStartDate())
                    || profile.getEndDate() != null && slice.workDate().isAfter(profile.getEndDate()))) {
                throw invalid("Tăng ca nằm ngoài thời gian làm việc của nhân viên #" + userId);
            }
            Long departmentId = user.getDepartmentId();
            for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
                LocalDate workDate = date;
                List<UserShiftSchedule> dateSchedules = userSchedules.stream()
                        .filter(s -> s.getScheduleDate().toLocalDate().equals(workDate)).toList();
                List<Attendance> dateAttendances = userAttendances.stream()
                        .filter(a -> a.getDate() != null && a.getDate().toLocalDate().equals(workDate)).toList();
                collectAttendanceInputs(periodId, revisionNumber, userId, dateAttendances,
                        logsByAttendanceId, attendanceInputBatch);
                List<EmployeeRequest> dateLeaves = userLeaves.stream()
                        .filter(l -> l.getStatus() == ApprovalStatus.APPROVED
                                && !workDate.isBefore(l.getStartDate().toLocalDate())
                                && !workDate.isAfter(l.getEndDate().toLocalDate())
                                && (isOvertime(l) || l.getDays() != null
                                && l.getDays().stream().anyMatch(day -> workDate.equals(day.getLeaveDate())
                                        && Boolean.TRUE.equals(day.getCountsAgainstPeriod()))))
                        .toList();
                List<EmployeeRequest> approvedOtAnchoredOnDate = userLeaves.stream()
                        .filter(l -> l.getStatus() == ApprovalStatus.APPROVED
                                && isOvertime(l)
                                && l.getStartDate() != null
                                && workDate.equals(l.getStartDate().toLocalDate()))
                        .toList();
                List<OvertimeSnapshotService.Slice> dateOvertime = userOvertime.stream()
                        .filter(slice -> workDate.equals(slice.workDate())).toList();
                boolean employed = !date.isBefore(profile.getStartDate())
                        && (profile.getEndDate() == null || !date.isAfter(profile.getEndDate()));
                if (!employed) {
                    if (!dateSchedules.isEmpty() || !dateAttendances.isEmpty()) {
                        throw invalid("Có lịch hoặc công ngoài thời gian làm việc của nhân viên #" + userId + " ngày " + date);
                    }
                    continue;
                }
                boolean approvedOt = dateLeaves.stream().anyMatch(this::isOvertime) || !dateOvertime.isEmpty();
                EffectiveDayRuleService.EffectiveDayRule dayRule = ruleResolver != null
                        ? ruleResolver.resolve(user, date, null)
                        : effectiveDayRuleService.resolve(user, date, null);
                boolean holiday = "HOLIDAY".equals(dayRule.otDayType());
                boolean isNonWorkingNonNominal = !dayRule.isWorkingDay() && !dayRule.countsInNominalWorkdays();
                boolean hasRealAttendance = dateAttendances.stream()
                        .anyMatch(a -> a.getStatus() != AttendanceStatus.APPROVED_LEAVE && a.getStatus() != AttendanceStatus.ABSENT);
                if (isNonWorkingNonNominal && hasRealAttendance && !approvedOt) {
                    boolean anyWorkingShiftOverride = dateSchedules.stream().anyMatch(s -> {
                        EffectiveDayRuleService.EffectiveDayRule sr = ruleResolver != null
                                ? ruleResolver.resolve(user, workDate, s.getShift())
                                : effectiveDayRuleService.resolve(user, workDate, s.getShift());
                        return sr.isWorkingDay() || sr.countsInNominalWorkdays();
                    });
                    if (!anyWorkingShiftOverride) {
                        throw invalid("Có chấm công ngày nghỉ/lễ của nhân viên #" + userId
                                + " ngày " + date + "; cần đơn tăng ca được duyệt trước khi khóa công");
                    }
                }
                List<UserShiftSchedule> effectiveSchedules = (!hasRealAttendance && !approvedOt)
                        ? dateSchedules.stream()
                                .filter(s -> {
                                    EffectiveDayRuleService.EffectiveDayRule sr = ruleResolver != null
                                            ? ruleResolver.resolve(user, workDate, s.getShift())
                                            : effectiveDayRuleService.resolve(user, workDate, s.getShift());
                                    return sr.isWorkingDay() || sr.countsInNominalWorkdays();
                                })
                                .toList()
                        : dateSchedules;
                if (effectiveSchedules.isEmpty() && dayRule.isWorkingDay()) {
                    throw invalid("Thiếu lịch phân ca của nhân viên #" + userId + " ngày " + date);
                }
                if (effectiveSchedules.isEmpty() && hasRealAttendance && !approvedOt) {
                    throw invalid("Có chấm công nhưng không có lịch phân ca của nhân viên #" + userId + " ngày " + date);
                }
                TimesheetDailyLine row = buildDay(periodId, revisionNumber, user, departmentId, date,
                        effectiveSchedules, dateAttendances, dateLeaves, approvedOtAnchoredOnDate, dateOvertime,
                        approvedCorrectionsByAttendance, profile, holiday, dayRule, ruleResolver);
                daily.add(row);
            }
            List<TimesheetDailyLine> userDays = daily.stream().filter(d -> d.getUserId().equals(userId)).toList();
            if (userDays.isEmpty()) continue;
            BigDecimal standard = sum(userDays, TimesheetDailyLine::getStandardHours);
            BigDecimal actual = sum(userDays, TimesheetDailyLine::getActualHours);
            BigDecimal paid = sum(userDays, TimesheetDailyLine::getPaidHours);
            BigDecimal unpaid = sum(userDays, TimesheetDailyLine::getUnpaidHours);
            BigDecimal overtime = sum(userDays, TimesheetDailyLine::getOvertimeHours);
            int unpaidLeaveDays = (int) userDays.stream().filter(d -> Boolean.TRUE.equals(d.getUnpaidLeaveWorkday())).count();
            long paidLeaveDays = userDays.stream().filter(d ->
                    ("PAID_LEAVE".equals(d.getSourceStatus()) || "PAID_PERSONAL_LEAVE".equals(d.getSourceStatus()))
                            && d.getStandardHours().signum() > 0).count();
            monthly.add(TimesheetLine.builder()
                    .periodId(periodId).revisionNumber(revisionNumber).userId(userId).departmentId(departmentId)
                    .standardHours(standard).actualHours(actual).paidHours(paid).unpaidHours(unpaid)
                    .unpaidLeaveWorkdays(unpaidLeaveDays).nominalWorkdays(userNominalWorkdays)
                    .lateMinutes(userDays.stream().mapToInt(TimesheetDailyLine::getLateMinutes).sum())
                    .earlyMinutes(userDays.stream().mapToInt(TimesheetDailyLine::getEarlyMinutes).sum())
                    .leaveDays(BigDecimal.valueOf(paidLeaveDays)).otHours(overtime).build());
        }
        flushAttendanceInputs(attendanceInputBatch);
        persistDailyLines(daily);
        lineRepository.saveAll(monthly);
        overtimeSnapshotService.save(periodId, revisionNumber, overtimeSlices);
    }

    private TimesheetDailyLine buildDay(Long periodId, int revision, User user, Long departmentId,
                                        LocalDate date, List<UserShiftSchedule> schedules,
                                        List<Attendance> attendances, List<EmployeeRequest> leaves,
                                        List<EmployeeRequest> approvedOtAnchoredOnDate,
                                        List<OvertimeSnapshotService.Slice> overtimeSlices,
                                        Map<Long, List<Long>> approvedCorrectionsByAttendance,
                                        EmploymentProfile profile, boolean holiday,
                                        EffectiveDayRuleService.EffectiveDayRule dayRule,
                                        EffectiveDayRuleService.PeriodRuleResolver ruleResolver) {
        Long userId = user.getId();
        String overtimeDayType = dayRule.otDayType();
        long standardMinutes = 0;
        List<EmployeeRequest> timeOff = leaves.stream().filter(l -> !isOvertime(l)).toList();
        if (leaves.stream().anyMatch(l -> {
            if (!isOvertime(l)) return false;
            EmployeeRequestPayload.LeavePayload lp = EmployeeRequestPayload.parseLeave(l.getPayloadJson());
            return lp.otShiftId() == null || lp.otStartLocalDateTime() == null || lp.otEndLocalDateTime() == null;
        })) {
            throw invalid("Đơn tăng ca cũ thiếu ca hoặc khoảng giờ xác thực ngày " + date);
        }
        if (timeOff.size() > 1) throw invalid("Nhiều đơn nghỉ cùng ngày của nhân viên #" + userId + " ngày " + date);
        EmployeeRequest leave = timeOff.isEmpty() ? null : timeOff.get(0);
        String leavePayType = null;
        if (leave != null) {
            leavePayType = leave.getDays() == null ? null : leave.getDays().stream()
                    .filter(day -> date.equals(day.getLeaveDate()) && Boolean.TRUE.equals(day.getCountsAgainstPeriod()))
                    .map(LeaveRequestDay::getPayType)
                    .findFirst().orElse(null);
            if (!Set.of("PAID_ANNUAL", "PAID_PERSONAL", "UNPAID", "SOCIAL_INSURANCE")
                    .contains(leavePayType == null ? "" : leavePayType)) {
                throw invalid("Đơn nghỉ thiếu phân bổ ngày hoặc loại hưởng lương ngày " + date);
            }
        }
        boolean paidLeave = "PAID_ANNUAL".equals(leavePayType) || "PAID_PERSONAL".equals(leavePayType);
        boolean unpaidLeave = "UNPAID".equals(leavePayType);
        boolean socialInsuranceLeave = "SOCIAL_INSURANCE".equals(leavePayType);
        if (leave != null && schedules.isEmpty() && !holiday) {
            throw invalid("Có đơn nghỉ nhưng thiếu lịch ca để xác định giờ công ngày " + date);
        }
        if (leave != null && attendances.stream().anyMatch(a -> a.getStatus() != AttendanceStatus.APPROVED_LEAVE
                && a.getStatus() != AttendanceStatus.ABSENT)) {
            throw invalid("Đơn nghỉ xung đột với chấm công của nhân viên #" + userId + " ngày " + date);
        }
        Map<Long, Attendance> attendanceByShift = new HashMap<>();
        for (Attendance a : attendances) {
            if (a.getShift() == null || attendanceByShift.putIfAbsent(a.getShift().getId(), a) != null) {
                throw invalid("Chấm công thiếu ca hoặc trùng ca của nhân viên #" + userId + " ngày " + date);
            }
        }
        long actualMinutes = 0;
        long paidMinutes = 0;
        long overtimeMinutes = overtimeSlices.stream().mapToLong(OvertimeSnapshotService.Slice::minutes).sum();
        int lateMinutes = 0;
        int earlyMinutes = 0;
        boolean hasExcusedStopWork = false;
        Map<Long, EffectiveDayRuleService.EffectiveDayRule> scheduleRulesByScheduleId = new TreeMap<>();
        List<String> references = new ArrayList<>();
        if (leave != null) references.add("leave:" + leave.getId());
        overtimeSlices.stream().map(OvertimeSnapshotService.Slice::leaveRequestId).distinct()
                .forEach(id -> references.add("overtime:" + id));
        Set<Long> approvedOtShiftIds = leaves.stream()
                .filter(this::isOvertime)
                .map(l -> EmployeeRequestPayload.parseLeave(l.getPayloadJson()).otShiftId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        EmployeeRequestPayload.LeavePayload leavePayload = leave != null
                ? EmployeeRequestPayload.parseLeave(leave.getPayloadJson())
                : null;
        for (UserShiftSchedule schedule : schedules) {
            Attendance a = attendanceByShift.remove(schedule.getShift().getId());
            references.add("schedule:" + schedule.getId());
            EffectiveDayRuleService.EffectiveDayRule rule = ruleResolver != null
                    ? ruleResolver.resolve(user, date, schedule.getShift())
                    : effectiveDayRuleService.resolve(user, date, schedule.getShift());
            if (schedule.getId() != null) {
                scheduleRulesByScheduleId.put(schedule.getId(), rule);
            }
            if (a != null) {
                references.add("attendance:" + a.getId());
                approvedCorrectionsByAttendance.getOrDefault(a.getId(), List.of()).stream().sorted()
                        .forEach(id -> references.add("correction:" + id));
            }
            if (!rule.countsInNominalWorkdays()) {
                if (a != null && a.getStatus() != AttendanceStatus.ABSENT
                        && a.getStatus() != AttendanceStatus.APPROVED_LEAVE && leave == null) {
                    validateAttendanceForSnapshot(a, schedule.getShift(), userId, date, rule, true, approvedOtAnchoredOnDate);
                }
                continue;
            }
            if (rule.isWorkingDay()) {
                if (leave != null) {
                    if (a != null && a.getStatus() != AttendanceStatus.APPROVED_LEAVE && a.getStatus() != AttendanceStatus.ABSENT) {
                        throw invalid("Công và đơn nghỉ không khớp ngày " + date);
                    }
                } else if (a == null) {
                    throw invalid("Chưa đối soát chấm công ca #" + schedule.getShift().getId() + " ngày " + date);
                } else if (a.getStatus() != AttendanceStatus.ABSENT) {
                    validateAttendanceForSnapshot(a, schedule.getShift(), userId, date, rule, true, approvedOtAnchoredOnDate);
                }
            }
            boolean isAbsent = a != null && a.getStatus() == AttendanceStatus.ABSENT;
            LocalDateTime checkInDt = (a != null && a.getCheckInTime() != null) ? a.getCheckInTime().toLocalDateTime() : null;
            LocalDateTime checkOutDt = (a != null && a.getCheckOutTime() != null) ? a.getCheckOutTime().toLocalDateTime() : null;
            EffectiveDayRuleService.ShiftEvaluation eval = effectiveDayRuleService.evaluateShift(
                    date, schedule.getShift(), rule, checkInDt, checkOutDt, isAbsent,
                    leavePayType,
                    leavePayload != null ? leavePayload.isPaid() : null,
                    leavePayload != null ? leavePayload.salaryRate() : null
            );
            standardMinutes += eval.standardMinutes();
            actualMinutes += eval.actualMinutes();
            paidMinutes += eval.paidMinutes();
            lateMinutes += eval.lateMinutes();
            earlyMinutes += eval.earlyMinutes();
            if ("EXCUSED_STOP_WORK".equals(eval.outcomeStatus())) {
                hasExcusedStopWork = true;
            }
        }
        for (Map.Entry<Long, Attendance> remaining : attendanceByShift.entrySet()) {
            Attendance a = remaining.getValue();
            if (!dayRule.countsInNominalWorkdays() && leave == null && a.getStatus() == AttendanceStatus.APPROVED_LEAVE) {
                continue;
            }
            if (!approvedOtShiftIds.contains(remaining.getKey())) {
                throw invalid("Chấm công có ca không thuộc lịch phân công ngày " + date);
            }
            references.add("attendance:" + a.getId());
            approvedCorrectionsByAttendance.getOrDefault(a.getId(), List.of()).stream().sorted()
                    .forEach(id -> references.add("correction:" + id));
            if (a.getStatus() == AttendanceStatus.ABSENT) continue;
            if (a.getStatus() == AttendanceStatus.APPROVED_LEAVE
                    || a.getStatus() == AttendanceStatus.PENDING_REMOTE
                    || a.getStatus() == AttendanceStatus.PENDING_REMOTE_CHECKOUT
                    || a.getStatus() == AttendanceStatus.REJECTED
                    || a.getStatus() == AttendanceStatus.FORGOT_CHECKOUT) {
                throw invalid("Chấm công tăng ca chưa xử lý xong của nhân viên #" + userId + " ngày " + date);
            }
            if (a.getCheckInTime() == null || a.getCheckOutTime() == null || a.getWorkedMinutes() == null
                    || a.getWorkedMinutes() < 0 || a.getCheckOutTime().before(a.getCheckInTime())) {
                throw invalid("Thiếu giờ vào/ra hợp lệ cho ca tăng ca của nhân viên #" + userId + " ngày " + date);
            }
            int ot = a.getOvertimeMinutes() == null ? 0 : a.getOvertimeMinutes();
            OptionalInt preloadedOt = attendanceService.calculateApprovedOvertimeMinutesPreloaded(
                    a.getShift(), a.getCheckInTime().toLocalDateTime(), a.getCheckOutTime().toLocalDateTime(),
                    approvedOtAnchoredOnDate);
            int verifiedOt = preloadedOt.isPresent()
                    ? preloadedOt.getAsInt()
                    : attendanceService.calculateApprovedOvertimeMinutes(a.getShift(), a.getUser(),
                            Date.valueOf(date), a.getCheckInTime().toLocalDateTime(), a.getCheckOutTime().toLocalDateTime());
            if (ot != verifiedOt || !Objects.equals(a.getWorkedMinutes(), verifiedOt)) {
                throw invalid("Giờ tăng ca lưu không khớp khoảng giờ đã duyệt ngày " + date);
            }
        }
        actualMinutes += overtimeMinutes;
        long unpaidMinutes = Math.max(standardMinutes - paidMinutes, 0);
        String source = hasExcusedStopWork && standardMinutes > 0 ? "EXCUSED_STOP_WORK"
                : "PAID_ANNUAL".equals(leavePayType) && standardMinutes > 0 ? "PAID_LEAVE"
                : "PAID_PERSONAL".equals(leavePayType) && standardMinutes > 0 ? "PAID_PERSONAL_LEAVE"
                : unpaidLeave && standardMinutes > 0 ? "UNPAID_LEAVE"
                : socialInsuranceLeave && standardMinutes > 0 ? "SOCIAL_INSURANCE_LEAVE"
                : actualMinutes > 0 ? "WORKED"
                : standardMinutes > 0 ? "ABSENT"
                : holiday ? "HOLIDAY" : "REST";
        String ruleProvenance = buildRuleProvenance(dayRule, scheduleRulesByScheduleId);
        return TimesheetDailyLine.builder().periodId(periodId).revisionNumber(revision).userId(userId)
                .workDate(date).departmentId(departmentId).standardHours(hours(standardMinutes))
                .actualHours(hours(actualMinutes)).paidHours(hours(paidMinutes)).unpaidHours(hours(unpaidMinutes))
                .overtimeHours(hours(overtimeMinutes)).unpaidLeaveWorkday(unpaidLeave && !hasExcusedStopWork && standardMinutes > 0)
                .overtimeDayType(null).overtimePolicyId(null)
                .lateMinutes(lateMinutes).earlyMinutes(earlyMinutes).sourceStatus(source)
                .sourceReference(String.join(",", references))
                .shiftSnapshotSha256(shiftSnapshotHash(schedules))
                .calendarSnapshotSha256(calendarSnapshotHash(date, holiday, overtimeDayType, ruleProvenance, ruleResolver))
                .employmentSnapshotSha256(employmentSnapshotHash(profile)).build();
    }

    private int validateAttendanceForSnapshot(Attendance a, Shift shift, Long userId, LocalDate date,
                                              EffectiveDayRuleService.EffectiveDayRule preloadedRule,
                                              boolean hasScheduledShift,
                                              List<EmployeeRequest> approvedOtAnchoredOnDate) {
        if (a.getStatus() == AttendanceStatus.APPROVED_LEAVE) {
            throw invalid("Có trạng thái nghỉ phép nhưng không có đơn đã duyệt ngày " + date);
        }
        if (a.getStatus() == AttendanceStatus.PENDING_REMOTE
                || a.getStatus() == AttendanceStatus.PENDING_REMOTE_CHECKOUT
                || a.getStatus() == AttendanceStatus.REJECTED
                || a.getStatus() == AttendanceStatus.FORGOT_CHECKOUT) {
            throw invalid("Chấm công chưa xử lý xong của nhân viên #" + userId + " ngày " + date);
        }
        if (a.getCheckInTime() == null || a.getCheckOutTime() == null || a.getWorkedMinutes() == null
                || a.getWorkedMinutes() < 0 || a.getCheckOutTime().before(a.getCheckInTime())) {
            throw invalid("Thiếu giờ vào/ra hợp lệ của nhân viên #" + userId + " ngày " + date);
        }
        Date sqlDate = Date.valueOf(date);
        LocalDateTime checkInDt = a.getCheckInTime().toLocalDateTime();
        LocalDateTime checkOutDt = a.getCheckOutTime().toLocalDateTime();
        OptionalInt preloadedWorked = attendanceService.calculateActualWorkingMinutesPreloaded(
                checkInDt, checkOutDt, shift, sqlDate, preloadedRule, hasScheduledShift, approvedOtAnchoredOnDate);
        int verifiedMinutes = preloadedWorked.isPresent()
                ? preloadedWorked.getAsInt()
                : attendanceService.calculateActualWorkingMinutes(checkInDt, checkOutDt, shift, a.getUser(), sqlDate);
        if (a.getWorkedMinutes() != verifiedMinutes) {
            throw invalid("Giờ công lưu chưa khớp giờ vào/ra và nghỉ giữa ca của nhân viên #"
                    + userId + " ngày " + date + "; cần đối soát trước khi khóa công");
        }
        int ot = a.getOvertimeMinutes() == null ? 0 : a.getOvertimeMinutes();
        OptionalInt preloadedOt = attendanceService.calculateApprovedOvertimeMinutesPreloaded(
                shift, checkInDt, checkOutDt, approvedOtAnchoredOnDate);
        int verifiedOt = preloadedOt.isPresent()
                ? preloadedOt.getAsInt()
                : attendanceService.calculateApprovedOvertimeMinutes(shift, a.getUser(), sqlDate, checkInDt, checkOutDt);
        if (ot != verifiedOt) throw invalid("Giờ tăng ca lưu không khớp khoảng giờ đã duyệt ngày " + date);
        if (ot < 0 || ot > a.getWorkedMinutes()) throw invalid("Số phút OT không hợp lệ ngày " + date);
        return ot;
    }

    private String buildRuleProvenance(EffectiveDayRuleService.EffectiveDayRule dayRule,
                                       Map<Long, EffectiveDayRuleService.EffectiveDayRule> scheduleRules) {
        if (dayRule == null && (scheduleRules == null || scheduleRules.isEmpty())) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        if (dayRule != null) {
            sb.append("day=").append(dayRule.provenanceSignature());
        }
        if (scheduleRules != null && !scheduleRules.isEmpty()) {
            for (Map.Entry<Long, EffectiveDayRuleService.EffectiveDayRule> entry : scheduleRules.entrySet()) {
                if (sb.length() > 0) sb.append(';');
                sb.append("sched#").append(entry.getKey()).append('=').append(entry.getValue().provenanceSignature());
            }
        }
        return sb.toString();
    }

    private String employmentSnapshotHash(EmploymentProfile profile) {
        String source = profile.getId() + "|" + profile.getEmploymentStatus() + "|"
                + profile.getStartDate() + "|" + profile.getEndDate() + "|"
                + profile.getProbationEndDate();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Map<Long, List<AttendanceLog>> preloadAttendanceLogs(List<Attendance> attendances) {
        if (attendanceLogRepository == null || attendances == null || attendances.isEmpty()) {
            return Map.of();
        }
        List<Long> attendanceIds = attendances.stream()
                .map(Attendance::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (attendanceIds.isEmpty()) {
            return Map.of();
        }
        List<AttendanceLog> allLogs = attendanceLogRepository.findByAttendanceIdInOrderByEventTimeAsc(attendanceIds);
        if (allLogs == null || allLogs.isEmpty()) {
            return Map.of();
        }
        return allLogs.stream()
                .filter(l -> l.getAttendanceId() != null)
                .collect(Collectors.groupingBy(AttendanceLog::getAttendanceId));
    }

    private void collectAttendanceInputs(Long periodId, int revision, Long userId, List<Attendance> attendances,
                                         Map<Long, List<AttendanceLog>> logsByAttendanceId,
                                         List<Object[]> batchBuffer) {
        for (Attendance attendance : attendances) {
            List<AttendanceLog> logs = attendance.getId() != null
                    ? logsByAttendanceId.getOrDefault(attendance.getId(), List.of())
                    : List.of();
            String logDigest = logs.stream()
                    .map(l -> String.join(":",
                            Objects.toString(l.getEventType(), ""),
                            Objects.toString(l.getEventTime(), ""),
                            Objects.toString(l.getVerifyMethod(), ""),
                            Objects.toString(l.getBranchId(), ""),
                            Objects.toString(l.getLatitude(), ""),
                            Objects.toString(l.getLongitude(), ""),
                            Objects.toString(l.getIpAddress(), ""),
                            Objects.toString(l.getSnapshotPath(), "")))
                    .collect(Collectors.joining(","));
            String context = String.join("|", Long.toString(attendance.getId()),
                    Objects.toString(attendance.getUser().getId(), ""),
                    Objects.toString(attendance.getDate(), ""),
                    attendance.getShift() == null ? "" : attendance.getShift().getId().toString(),
                    Objects.toString(attendance.getNightMinutes(), ""),
                    logDigest);
            String baseSource = context + "|" + attendance.getStatus() + "|"
                    + attendance.getNote() + "|" + attendance.getCheckInTime() + "|"
                    + attendance.getCheckOutTime() + "|" + attendance.getWorkedMinutes();
            try {
                String contextHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(context.getBytes(StandardCharsets.UTF_8)));
                String baseHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(baseSource.getBytes(StandardCharsets.UTF_8)));
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest((baseSource + "|" + attendance.getOvertimeMinutes())
                                .getBytes(StandardCharsets.UTF_8)));
                batchBuffer.add(new Object[]{
                        periodId, revision, userId, attendance.getDate(), attendance.getId(), hash, baseHash,
                        contextHash, attendance.getStatus() == null ? null : attendance.getStatus().name(),
                        attendance.getCheckInTime(), attendance.getCheckOutTime(),
                        attendance.getWorkedMinutes(), attendance.getOvertimeMinutes()
                });
            } catch (java.security.NoSuchAlgorithmException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    private void flushAttendanceInputs(List<Object[]> batchBuffer) {
        if (batchBuffer.isEmpty() || jdbc == null) {
            return;
        }
        String sql = """
                INSERT INTO timesheet_attendance_inputs
                  (period_id, revision_number, user_id, work_date, attendance_id,
                   input_sha256, base_input_sha256, context_sha256, attendance_status,
                   check_in_at, check_out_at, total_minutes, overtime_minutes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        if (jdbc.getDataSource() != null) {
            jdbc.batchUpdate(sql, batchBuffer);
        } else {
            for (Object[] args : batchBuffer) {
                jdbc.update(sql, args);
            }
        }
    }

    private void persistDailyLines(List<TimesheetDailyLine> daily) {
        if (daily.isEmpty()) {
            return;
        }
        if (jdbc == null || jdbc.getDataSource() == null) {
            dailyRepository.saveAll(daily);
            return;
        }
        java.sql.Timestamp nowTs = java.sql.Timestamp.valueOf(LocalDateTime.now());
        String sql = """
                INSERT INTO timesheet_daily_lines
                  (period_id, revision_number, user_id, work_date, department_id,
                   standard_hours, actual_hours, paid_hours, unpaid_hours, overtime_hours,
                   overtime_day_type, overtime_policy_id, unpaid_leave_workday,
                   late_minutes, early_minutes, source_status, source_reference,
                   shift_snapshot_sha256, calendar_snapshot_sha256, employment_snapshot_sha256,
                   created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        List<Object[]> batch = new ArrayList<>(daily.size());
        for (TimesheetDailyLine d : daily) {
            batch.add(new Object[]{
                    d.getPeriodId(), d.getRevisionNumber(), d.getUserId(), Date.valueOf(d.getWorkDate()),
                    d.getDepartmentId(), d.getStandardHours(), d.getActualHours(), d.getPaidHours(),
                    d.getUnpaidHours(), d.getOvertimeHours(), d.getOvertimeDayType(), d.getOvertimePolicyId(),
                    Boolean.TRUE.equals(d.getUnpaidLeaveWorkday()), d.getLateMinutes(), d.getEarlyMinutes(),
                    d.getSourceStatus(), d.getSourceReference(), d.getShiftSnapshotSha256(),
                    d.getCalendarSnapshotSha256(), d.getEmploymentSnapshotSha256(), nowTs
            });
        }
        jdbc.batchUpdate(sql, batch);
    }

    private String calendarSnapshotHash(LocalDate date, boolean holiday, String overtimeDayType, String ruleProvenance,
                                        EffectiveDayRuleService.PeriodRuleResolver ruleResolver) {
        boolean isWorking = ruleResolver != null
                ? ruleResolver.isWorkingDay(date)
                : workingDayService.isWorkingDay(date);
        String source = date + "|" + isWorking + "|" + holiday
                + "|" + overtimeDayType
                + (ruleProvenance != null ? "|" + ruleProvenance : "");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String shiftSnapshotHash(List<UserShiftSchedule> schedules) {
        StringBuilder snapshot = new StringBuilder();
        schedules.stream().sorted(Comparator.comparing(UserShiftSchedule::getId)).forEach(schedule -> {
            Shift shift = schedule.getShift();
            snapshot.append(schedule.getId()).append('|').append(shift.getId()).append('|')
                    .append(shift.getStartTime()).append('|').append(shift.getEndTime()).append('|')
                    .append(shift.getBreakStartTime()).append('|').append(shift.getBreakEndTime()).append('|')
                    .append(shift.getBreakDurationMinutes()).append('|').append(shift.getIsOvernight()).append('|')
                    .append(shift.getNightAllowancePercent()).append('|').append(shift.getIsSplitShift()).append('|')
                    .append(shift.getStatus()).append(';');
        });
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(snapshot.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private long shiftMinutes(Shift shift) {
        if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null) {
            throw invalid("Ca chưa có giờ bắt đầu/kết thúc");
        }
        long duration = Duration.between(shift.getStartTime(), shift.getEndTime()).toMinutes();
        if (duration <= 0) duration += 24 * 60;
        long breakMinutes = shift.getBreakDurationMinutes() == null ? 0 : shift.getBreakDurationMinutes();
        if (shift.getBreakStartTime() != null && shift.getBreakEndTime() != null) {
            breakMinutes = Duration.between(shift.getBreakStartTime(), shift.getBreakEndTime()).toMinutes();
            if (breakMinutes < 0) breakMinutes += 24 * 60;
        }
        if (breakMinutes < 0 || duration <= breakMinutes) throw invalid("Thời lượng hoặc giờ nghỉ của ca không hợp lệ");
        return duration - breakMinutes;
    }

    private boolean isHoliday(LocalDate date, List<CalendarException> holidays) {
        return holidays.stream().anyMatch(h -> h != null && h.isPublicHoliday() && h.matchesDate(date));
    }

    private BigDecimal sum(List<TimesheetDailyLine> days, Function<TimesheetDailyLine, BigDecimal> getter) {
        return days.stream().map(getter).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean isOvertime(EmployeeRequest request) {
        return request != null && request.getRequestType() == EmployeeRequestType.OVERTIME;
    }

    private BigDecimal hours(long minutes) {
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private AppException invalid(String message) {
        return new AppException(ErrorCode.VAL_INVALID_INPUT, message);
    }
}
