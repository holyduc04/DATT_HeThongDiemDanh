package com.attendance.module.attendance.service;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.AttendanceCorrection;
import com.attendance.module.attendance.model.TimesheetDailyLine;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.repository.AttendanceCorrectionRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetDailyLineRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.model.PublicHoliday;
import com.attendance.module.leave.repository.LeaveRequestRepository;
import com.attendance.module.leave.repository.PublicHolidayRepository;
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
    private final LeaveRequestRepository leaveRepository;
    private final AttendanceCorrectionRepository correctionRepository;
    private final PublicHolidayRepository holidayRepository;
    private final WorkingDayService workingDayService;
    private final AttendanceService attendanceService;
    private final OvertimePolicyService overtimePolicyService;
    private final OvertimeSnapshotService overtimeSnapshotService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.schedule.repository.ShiftRepository shiftRepository;
    private final TimesheetDailyLineRepository dailyRepository;
    private final TimesheetLineRepository lineRepository;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional
    public void snapshot(Long periodId, int revisionNumber, int month, int year) {
        YearMonth period = YearMonth.of(year, month);
        LocalDate first = period.atDay(1);
        LocalDate last = period.atEndOfMonth();
        if (last.isAfter(LocalDate.now())) {
            throw invalid("Chưa kết thúc kỳ công " + month + "/" + year);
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
        List<LeaveRequest> leaves = leaveRepository.findOverlappingPeriod(
                Date.valueOf(first.minusDays(1)), Date.valueOf(last));
        Map<Long, List<Long>> approvedCorrectionsByAttendance = correctionRepository
                .findByStatusAndTargetDateBetween(ApprovalStatus.APPROVED, Date.valueOf(first), Date.valueOf(last))
                .stream().filter(c -> c.getAttendance() != null)
                .collect(Collectors.groupingBy(c -> c.getAttendance().getId(),
                        Collectors.mapping(AttendanceCorrection::getId, Collectors.toList())));
        List<OvertimeSnapshotService.Slice> overtimeSlices = overtimeSnapshotService.capture(
                first, last, overtimeSourceAttendances, leaves);
        Map<Long, EmploymentProfile> profiles = employmentProfileRepository.findAll().stream()
                .collect(Collectors.toMap(EmploymentProfile::getUserId, Function.identity()));
        Map<Long, User> users = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<PublicHoliday> holidays = holidayRepository.findAll();

        Set<Long> candidates = new TreeSet<>();
        // Every employment interval overlapping this period must be reconciled, even if no
        // salary decision, schedule or attendance has been entered yet.
        profiles.values().stream()
                .filter(p -> p.getStartDate() != null && !p.getStartDate().isAfter(last)
                        && (p.getEndDate() == null || !p.getEndDate().isBefore(first)))
                .map(EmploymentProfile::getUserId).forEach(candidates::add);
        salaryVersionRepository.findAll().stream()
                .filter(v -> (v.getStatus() == ContractSalaryVersionStatus.ACTIVE
                        || v.getStatus() == ContractSalaryVersionStatus.SUPERSEDED)
                        && v.getEffectiveDate() != null && !v.getEffectiveDate().isAfter(last))
                .map(ContractSalaryVersion::getUserId).forEach(candidates::add);
        schedules.stream().map(s -> s.getUser().getId()).forEach(candidates::add);
        attendances.stream().map(a -> a.getUser().getId()).forEach(candidates::add);
        overtimeSlices.stream().map(OvertimeSnapshotService.Slice::userId).forEach(candidates::add);
        leaves.stream().filter(l -> l.getStatus() == ApprovalStatus.APPROVED && !isOvertime(l))
                .map(l -> l.getUser().getId()).forEach(candidates::add);

        Map<Long, List<UserShiftSchedule>> schedulesByUser = schedules.stream()
                .collect(Collectors.groupingBy(s -> s.getUser().getId()));
        Map<Long, List<Attendance>> attendanceByUser = attendances.stream()
                .collect(Collectors.groupingBy(a -> a.getUser().getId()));
        Map<Long, List<LeaveRequest>> leaveByUser = leaves.stream()
                .collect(Collectors.groupingBy(l -> l.getUser().getId()));
        Map<Long, List<OvertimeSnapshotService.Slice>> overtimeByUser = overtimeSlices.stream()
                .collect(Collectors.groupingBy(OvertimeSnapshotService.Slice::userId));
        int nominalWorkdays = 0;
        for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
            if (workingDayService.isWorkingDay(date) && !isHoliday(date, holidays)) nominalWorkdays++;
        }
        if (nominalWorkdays == 0) throw invalid("Kỳ công không có ngày làm việc tiêu chuẩn");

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
            List<UserShiftSchedule> userSchedules = schedulesByUser.getOrDefault(userId, List.of());
            List<Attendance> userAttendances = attendanceByUser.getOrDefault(userId, List.of());
            // Overnight OT on the first day may use an attendance anchored in the
            // previous month. Capture it in both revisions before comparing OT.
            saveAttendanceInputs(periodId, revisionNumber, userId, overtimeSourceAttendances.stream()
                    .filter(a -> a.getUser().getId().equals(userId)
                            && a.getDate().toLocalDate().equals(first.minusDays(1))).toList());
            List<LeaveRequest> userLeaves = leaveByUser.getOrDefault(userId, List.of());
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
                saveAttendanceInputs(periodId, revisionNumber, userId, dateAttendances);
                List<LeaveRequest> dateLeaves = userLeaves.stream()
                        .filter(l -> l.getStatus() == ApprovalStatus.APPROVED
                                && !workDate.isBefore(l.getStartDate().toLocalDate())
                                && !workDate.isAfter(l.getEndDate().toLocalDate())
                                && (isOvertime(l) || l.getDays() != null
                                && l.getDays().stream().anyMatch(day -> workDate.equals(day.getLeaveDate()))))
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
                boolean holiday = isHoliday(date, holidays);
                boolean approvedOt = dateLeaves.stream().anyMatch(this::isOvertime) || !dateOvertime.isEmpty();
                if ((!workingDayService.isWorkingDay(date) || holiday)
                        && !dateAttendances.isEmpty() && !approvedOt) {
                    throw invalid("Có chấm công ngày nghỉ/lễ của nhân viên #" + userId
                            + " ngày " + date + "; cần đơn tăng ca được duyệt trước khi khóa công");
                }
                // Overlay: vào ngày nghỉ lễ hoặc nghỉ hoán đổi không có chấm công, bỏ qua dòng ca gốc cũ trong user_shift_schedules
                List<UserShiftSchedule> effectiveSchedules = ((!workingDayService.isWorkingDay(date) || holiday) && dateAttendances.isEmpty() && !approvedOt)
                        ? List.of()
                        : dateSchedules;
                if (effectiveSchedules.isEmpty() && workingDayService.isWorkingDay(date) && !holiday) {
                    // Áp dụng tự động Ca hành chính chuẩn (08:00 - 17:00) khi nhân viên chưa có phân ca riêng
                    Shift defaultShift = resolveDefaultStandardShift();
                    if (defaultShift != null) {
                        UserShiftSchedule fallbackSchedule = new UserShiftSchedule();
                        fallbackSchedule.setUser(user);
                        fallbackSchedule.setShift(defaultShift);
                        fallbackSchedule.setScheduleDate(Date.valueOf(date));
                        effectiveSchedules = List.of(fallbackSchedule);
                    } else {
                        throw invalid("Thiếu lịch phân ca của nhân viên #" + userId + " ngày " + date);
                    }
                }
                if (effectiveSchedules.isEmpty() && !dateAttendances.isEmpty()) {
                    throw invalid("Có chấm công nhưng không có lịch phân ca của nhân viên #" + userId + " ngày " + date);
                }
                TimesheetDailyLine row = buildDay(periodId, revisionNumber, userId, departmentId, date,
                        effectiveSchedules, dateAttendances, dateLeaves, dateOvertime,
                        approvedCorrectionsByAttendance, profile, holiday);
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
                    .unpaidLeaveWorkdays(unpaidLeaveDays).nominalWorkdays(nominalWorkdays)
                    .lateMinutes(userDays.stream().mapToInt(TimesheetDailyLine::getLateMinutes).sum())
                    .earlyMinutes(userDays.stream().mapToInt(TimesheetDailyLine::getEarlyMinutes).sum())
                    .leaveDays(BigDecimal.valueOf(paidLeaveDays)).otHours(overtime).build());
        }
        dailyRepository.saveAll(daily);
        lineRepository.saveAll(monthly);
        overtimeSnapshotService.save(periodId, revisionNumber, overtimeSlices);
    }

    private TimesheetDailyLine buildDay(Long periodId, int revision, Long userId, Long departmentId,
                                        LocalDate date, List<UserShiftSchedule> schedules,
                                        List<Attendance> attendances, List<LeaveRequest> leaves,
                                        List<OvertimeSnapshotService.Slice> overtimeSlices,
                                        Map<Long, List<Long>> approvedCorrectionsByAttendance,
                                        EmploymentProfile profile, boolean holiday) {
        String overtimeDayType = overtimePolicyService.dayType(date);
        long standardMinutes = "WORKDAY".equals(overtimeDayType)
                ? schedules.stream().mapToLong(s -> shiftMinutes(s.getShift())).sum() : 0;
        List<LeaveRequest> timeOff = leaves.stream().filter(l -> !isOvertime(l)).toList();
        if (leaves.stream().anyMatch(l -> isOvertime(l)
                && (l.getOtShiftId() == null || l.getOtStartAt() == null || l.getOtEndAt() == null))) {
            throw invalid("Đơn tăng ca cũ thiếu ca hoặc khoảng giờ xác thực ngày " + date);
        }
        if (timeOff.size() > 1) throw invalid("Nhiều đơn nghỉ cùng ngày của nhân viên #" + userId + " ngày " + date);
        LeaveRequest leave = timeOff.isEmpty() ? null : timeOff.get(0);
        String leavePayType = null;
        if (leave != null) {
            leavePayType = leave.getDays() == null ? null : leave.getDays().stream()
                    .filter(day -> date.equals(day.getLeaveDate()))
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
        List<String> references = new ArrayList<>();
        if (leave != null) references.add("leave:" + leave.getId());
        overtimeSlices.stream().map(OvertimeSnapshotService.Slice::leaveRequestId).distinct()
                .forEach(id -> references.add("overtime:" + id));
        for (UserShiftSchedule schedule : schedules) {
            long shiftMinutes = shiftMinutes(schedule.getShift());
            Attendance a = attendanceByShift.remove(schedule.getShift().getId());
            references.add("schedule:" + schedule.getId());
            if (leave != null) {
                paidMinutes += paidLeave ? shiftMinutes : 0;
                if (a != null && a.getStatus() != AttendanceStatus.APPROVED_LEAVE
                        && a.getStatus() != AttendanceStatus.ABSENT) {
                    throw invalid("Công và đơn nghỉ không khớp ngày " + date);
                }
                continue;
            }
            if (a == null) {
                throw invalid("Chưa đối soát chấm công ca #" + schedule.getShift().getId() + " ngày " + date);
            }
            references.add("attendance:" + a.getId());
            approvedCorrectionsByAttendance.getOrDefault(a.getId(), List.of()).stream().sorted()
                    .forEach(id -> references.add("correction:" + id));
            if (a.getStatus() == AttendanceStatus.ABSENT) continue;
            if (a.getStatus() == AttendanceStatus.APPROVED_LEAVE) {
                throw invalid("Có trạng thái nghỉ phép nhưng không có đơn đã duyệt ngày " + date);
            }
            if (a.getStatus() == AttendanceStatus.PENDING_REMOTE || a.getStatus() == AttendanceStatus.REJECTED
                    || a.getStatus() == AttendanceStatus.FORGOT_CHECKOUT) {
                throw invalid("Chấm công chưa xử lý xong của nhân viên #" + userId + " ngày " + date);
            }
            if (a.getCheckInTime() == null || a.getCheckOutTime() == null || a.getTotalHours() == null
                    || a.getTotalHours() < 0 || a.getCheckOutTime().before(a.getCheckInTime())) {
                throw invalid("Thiếu giờ vào/ra hợp lệ của nhân viên #" + userId + " ngày " + date);
            }
            int verifiedMinutes = attendanceService.calculateActualWorkingMinutes(
                    a.getCheckInTime().toLocalDateTime(), a.getCheckOutTime().toLocalDateTime(),
                    schedule.getShift(), a.getUser(), Date.valueOf(date));
            if (a.getTotalHours() != verifiedMinutes) {
                throw invalid("Giờ công lưu chưa khớp giờ vào/ra và nghỉ giữa ca của nhân viên #"
                        + userId + " ngày " + date + "; cần đối soát trước khi khóa công");
            }
            int ot = a.getOvertimeMinutes() == null ? 0 : a.getOvertimeMinutes();
            int verifiedOt = attendanceService.calculateApprovedOvertimeMinutes(schedule.getShift(), a.getUser(),
                    Date.valueOf(date), a.getCheckInTime().toLocalDateTime(), a.getCheckOutTime().toLocalDateTime());
            if (ot != verifiedOt) throw invalid("Giờ tăng ca lưu không khớp khoảng giờ đã duyệt ngày " + date);
            if (ot < 0 || ot > a.getTotalHours()) throw invalid("Số phút OT không hợp lệ ngày " + date);
            actualMinutes += a.getTotalHours() - ot;
            paidMinutes += "WORKDAY".equals(overtimeDayType)
                    ? Math.min(a.getTotalHours() - ot, shiftMinutes) : 0;
            LocalDateTime plannedStart = date.atTime(schedule.getShift().getStartTime());
            LocalDateTime plannedEnd = date.atTime(schedule.getShift().getEndTime());
            if (!plannedEnd.isAfter(plannedStart)) plannedEnd = plannedEnd.plusDays(1);
            lateMinutes += Math.max(0, (int) Duration.between(plannedStart,
                    a.getCheckInTime().toLocalDateTime()).toMinutes());
            earlyMinutes += Math.max(0, (int) Duration.between(a.getCheckOutTime().toLocalDateTime(),
                    plannedEnd).toMinutes());
        }
        if (!attendanceByShift.isEmpty()) {
            throw invalid("Chấm công có ca không thuộc lịch phân công ngày " + date);
        }
        actualMinutes += overtimeMinutes;
        long unpaidMinutes = Math.max(standardMinutes - paidMinutes, 0);
        String source = "PAID_ANNUAL".equals(leavePayType) && standardMinutes > 0 ? "PAID_LEAVE"
                : "PAID_PERSONAL".equals(leavePayType) && standardMinutes > 0 ? "PAID_PERSONAL_LEAVE"
                : unpaidLeave && standardMinutes > 0 ? "UNPAID_LEAVE"
                : socialInsuranceLeave && standardMinutes > 0 ? "SOCIAL_INSURANCE_LEAVE"
                : actualMinutes > 0 ? "WORKED" : standardMinutes > 0 ? "ABSENT"
                : holiday ? "HOLIDAY" : "REST";
        return TimesheetDailyLine.builder().periodId(periodId).revisionNumber(revision).userId(userId)
                .workDate(date).departmentId(departmentId).standardHours(hours(standardMinutes))
                .actualHours(hours(actualMinutes)).paidHours(hours(paidMinutes)).unpaidHours(hours(unpaidMinutes))
                .overtimeHours(hours(overtimeMinutes)).unpaidLeaveWorkday(unpaidLeave && standardMinutes > 0)
                .overtimeDayType(null).overtimePolicyId(null)
                .lateMinutes(lateMinutes).earlyMinutes(earlyMinutes).sourceStatus(source)
                .sourceReference(String.join(",", references))
                .shiftSnapshotSha256(shiftSnapshotHash(schedules))
                .calendarSnapshotSha256(calendarSnapshotHash(date, holiday, overtimeDayType))
                .employmentSnapshotSha256(employmentSnapshotHash(profile)).build();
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

    private void saveAttendanceInputs(Long periodId, int revision, Long userId, List<Attendance> attendances) {
        for (Attendance attendance : attendances) {
            String context = String.join("|", Long.toString(attendance.getId()),
                    Objects.toString(attendance.getUser().getId(), ""),
                    Objects.toString(attendance.getDate(), ""),
                    attendance.getShift() == null ? "" : attendance.getShift().getId().toString(),
                    attendance.getBranch() == null ? "" : attendance.getBranch().getId().toString(),
                    Objects.toString(attendance.getNightHours(), ""),
                    Objects.toString(attendance.getBreakDurationMinutes(), ""),
                    Objects.toString(attendance.getIsOvernight(), ""),
                    Objects.toString(attendance.getIsCrossBranch(), ""),
                    Objects.toString(attendance.getVerificationMode(), ""),
                    Objects.toString(attendance.getActualLatitude(), ""),
                    Objects.toString(attendance.getActualLongitude(), ""),
                    Objects.toString(attendance.getActualAccuracy(), ""),
                    Objects.toString(attendance.getActualDistanceMeters(), ""),
                    Objects.toString(attendance.getActualIp(), ""),
                    Objects.toString(attendance.getCheckOutLatitude(), ""),
                    Objects.toString(attendance.getCheckOutLongitude(), ""),
                    Objects.toString(attendance.getCheckOutAccuracy(), ""),
                    Objects.toString(attendance.getCheckOutDistanceMeters(), ""),
                    Objects.toString(attendance.getCheckOutIp(), ""),
                    Objects.toString(attendance.getSnapshotPath(), ""),
                    Objects.toString(attendance.getSnapshotOutPath(), ""));
            String baseSource = context + "|" + attendance.getStatus() + "|"
                    + attendance.getNote() + "|" + attendance.getCheckInTime() + "|"
                    + attendance.getCheckOutTime() + "|" + attendance.getTotalHours();
            try {
                String contextHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(context.getBytes(StandardCharsets.UTF_8)));
                String baseHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(baseSource.getBytes(StandardCharsets.UTF_8)));
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest((baseSource + "|" + attendance.getOvertimeMinutes())
                                .getBytes(StandardCharsets.UTF_8)));
                jdbc.update("""
                        INSERT INTO timesheet_attendance_inputs
                          (period_id, revision_number, user_id, work_date, attendance_id,
                           input_sha256, base_input_sha256, context_sha256, attendance_status,
                           check_in_at, check_out_at, total_minutes, overtime_minutes)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, periodId, revision, userId, attendance.getDate(), attendance.getId(), hash, baseHash,
                        contextHash, attendance.getStatus() == null ? null : attendance.getStatus().name(),
                        attendance.getCheckInTime(), attendance.getCheckOutTime(),
                        attendance.getTotalHours(), attendance.getOvertimeMinutes());
            } catch (java.security.NoSuchAlgorithmException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    private String calendarSnapshotHash(LocalDate date, boolean holiday, String overtimeDayType) {
        String source = date + "|" + workingDayService.isWorkingDay(date) + "|" + holiday
                + "|" + overtimeDayType;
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

    private boolean isHoliday(LocalDate date, List<PublicHoliday> holidays) {
        return holidays.stream().filter(h -> h.getStatus() == AccountStatus.ACTIVE)
                .anyMatch(h -> {
                    if (h.getStartDate() == null || h.getEndDate() == null) return false;
                    if (Boolean.TRUE.equals(h.getIsRecurringYearly())) {
                        MonthDay current = MonthDay.from(date);
                        MonthDay start = MonthDay.from(h.getStartDate());
                        MonthDay end = MonthDay.from(h.getEndDate());
                        return start.compareTo(end) <= 0
                                ? current.compareTo(start) >= 0 && current.compareTo(end) <= 0
                                : current.compareTo(start) >= 0 || current.compareTo(end) <= 0;
                    }
                    return !date.isBefore(h.getStartDate()) && !date.isAfter(h.getEndDate());
                });
    }

    private BigDecimal sum(List<TimesheetDailyLine> days, Function<TimesheetDailyLine, BigDecimal> getter) {
        return days.stream().map(getter).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean isOvertime(LeaveRequest request) {
        return "OVERTIME".equals(request.getRequestKind());
    }

    private BigDecimal hours(long minutes) {
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private Shift resolveDefaultStandardShift() {
        if (shiftRepository == null) {
            return null;
        }
        return shiftRepository.findByShiftCode("CA_HANH_CHINH")
                .orElseGet(() -> shiftRepository.findAll().stream()
                        .filter(s -> s.getStatus() == AccountStatus.ACTIVE)
                        .findFirst()
                        .orElse(null));
    }

    private AppException invalid(String message) {
        return new AppException(ErrorCode.VAL_INVALID_INPUT, message);
    }
}
