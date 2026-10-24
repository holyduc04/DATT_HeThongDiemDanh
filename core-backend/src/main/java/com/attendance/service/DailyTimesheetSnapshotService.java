package com.attendance.service;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import com.attendance.model.*;
import com.attendance.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
    private final PublicHolidayRepository holidayRepository;
    private final WorkingDayService workingDayService;
    private final AttendanceService attendanceService;
    private final TimesheetDailyLineRepository dailyRepository;
    private final TimesheetLineRepository lineRepository;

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
        List<Attendance> attendances = attendanceRepository.findByDateBetweenOrderByDateAsc(Date.valueOf(first), Date.valueOf(last));
        List<LeaveRequest> leaves = leaveRepository.findOverlappingPeriod(Date.valueOf(first), Date.valueOf(last));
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
        leaves.stream().filter(l -> l.getStatus() == ApprovalStatus.APPROVED && !isOvertimeType(l.getType()))
                .map(l -> l.getUser().getId()).forEach(candidates::add);

        Map<Long, List<UserShiftSchedule>> schedulesByUser = schedules.stream()
                .collect(Collectors.groupingBy(s -> s.getUser().getId()));
        Map<Long, List<Attendance>> attendanceByUser = attendances.stream()
                .collect(Collectors.groupingBy(a -> a.getUser().getId()));
        Map<Long, List<LeaveRequest>> leaveByUser = leaves.stream()
                .collect(Collectors.groupingBy(l -> l.getUser().getId()));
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
            List<LeaveRequest> userLeaves = leaveByUser.getOrDefault(userId, List.of());
            Long departmentId = user.getDepartmentId();
            for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
                LocalDate workDate = date;
                List<UserShiftSchedule> dateSchedules = userSchedules.stream()
                        .filter(s -> s.getScheduleDate().toLocalDate().equals(workDate)).toList();
                List<Attendance> dateAttendances = userAttendances.stream()
                        .filter(a -> a.getDate() != null && a.getDate().toLocalDate().equals(workDate)).toList();
                List<LeaveRequest> dateLeaves = userLeaves.stream()
                        .filter(l -> l.getStatus() == ApprovalStatus.APPROVED
                                && !workDate.isBefore(l.getStartDate().toLocalDate())
                                && !workDate.isAfter(l.getEndDate().toLocalDate()))
                        .toList();
                boolean employed = !date.isBefore(profile.getStartDate())
                        && (profile.getEndDate() == null || !date.isAfter(profile.getEndDate()));
                if (!employed) {
                    if (!dateSchedules.isEmpty() || !dateAttendances.isEmpty()) {
                        throw invalid("Có lịch hoặc công ngoài thời gian làm việc của nhân viên #" + userId + " ngày " + date);
                    }
                    continue;
                }
                boolean holiday = isHoliday(date, holidays);
                if ((!workingDayService.isWorkingDay(date) || holiday)
                        && (!dateSchedules.isEmpty() || !dateAttendances.isEmpty())) {
                    throw invalid("Có ca hoặc chấm công ngày nghỉ/lễ của nhân viên #" + userId
                            + " ngày " + date + "; cần chính sách trả lương ngày nghỉ/lễ trước khi khóa công");
                }
                if (dateSchedules.isEmpty() && workingDayService.isWorkingDay(date) && !holiday) {
                    throw invalid("Thiếu lịch phân ca của nhân viên #" + userId + " ngày " + date);
                }
                if (dateSchedules.isEmpty() && !dateAttendances.isEmpty()) {
                    throw invalid("Có chấm công nhưng không có lịch phân ca của nhân viên #" + userId + " ngày " + date);
                }
                TimesheetDailyLine row = buildDay(periodId, revisionNumber, userId, departmentId, date,
                        dateSchedules, dateAttendances, dateLeaves, holiday);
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
            long paidLeaveDays = userDays.stream().filter(d -> "PAID_LEAVE".equals(d.getSourceStatus())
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
    }

    private TimesheetDailyLine buildDay(Long periodId, int revision, Long userId, Long departmentId,
                                        LocalDate date, List<UserShiftSchedule> schedules,
                                        List<Attendance> attendances, List<LeaveRequest> leaves, boolean holiday) {
        long standardMinutes = schedules.stream().mapToLong(s -> shiftMinutes(s.getShift())).sum();
        List<LeaveRequest> timeOff = leaves.stream().filter(l -> !isOvertimeType(l.getType())).toList();
        if (timeOff.size() > 1) throw invalid("Nhiều đơn nghỉ cùng ngày của nhân viên #" + userId + " ngày " + date);
        LeaveRequest leave = timeOff.isEmpty() ? null : timeOff.get(0);
        boolean paidLeave = leave != null && "NGHI_PHEP".equals(leave.getType());
        boolean unpaidLeave = leave != null && ("NGHI_KHONG_LUONG".equals(leave.getType())
                || "UNPAID_LEAVE".equals(leave.getType()));
        if (leave != null && !paidLeave && !unpaidLeave) {
            throw invalid("Chưa có quy tắc hưởng lương cho loại nghỉ " + leave.getType() + " ngày " + date);
        }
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
        long overtimeMinutes = 0;
        int lateMinutes = 0;
        int earlyMinutes = 0;
        List<String> references = new ArrayList<>();
        if (leave != null) references.add("leave:" + leave.getId());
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
            actualMinutes += a.getTotalHours();
            int ot = a.getOvertimeMinutes() == null ? 0 : a.getOvertimeMinutes();
            if (ot < 0 || ot > a.getTotalHours()) throw invalid("Số phút OT không hợp lệ ngày " + date);
            paidMinutes += Math.min(a.getTotalHours() - ot, shiftMinutes);
            overtimeMinutes += ot;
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
        boolean otApproved = leaves.stream().anyMatch(l -> isOvertimeType(l.getType()));
        if (overtimeMinutes > 0 && !otApproved) throw invalid("Giờ OT chưa có đơn phê duyệt ngày " + date);
        long unpaidMinutes = Math.max(standardMinutes - paidMinutes, 0);
        String source = paidLeave && standardMinutes > 0 ? "PAID_LEAVE"
                : unpaidLeave && standardMinutes > 0 ? "UNPAID_LEAVE"
                : actualMinutes > 0 ? "WORKED" : standardMinutes > 0 ? "ABSENT"
                : holiday ? "HOLIDAY" : "REST";
        return TimesheetDailyLine.builder().periodId(periodId).revisionNumber(revision).userId(userId)
                .workDate(date).departmentId(departmentId).standardHours(hours(standardMinutes))
                .actualHours(hours(actualMinutes)).paidHours(hours(paidMinutes)).unpaidHours(hours(unpaidMinutes))
                .overtimeHours(hours(overtimeMinutes)).unpaidLeaveWorkday(unpaidLeave && standardMinutes > 0)
                .lateMinutes(lateMinutes).earlyMinutes(earlyMinutes).sourceStatus(source)
                .sourceReference(String.join(",", references)).build();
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

    private boolean isOvertimeType(String type) {
        return "OT".equals(type) || "TANG_CA".equals(type) || "OVERTIME".equals(type);
    }

    private BigDecimal hours(long minutes) {
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private AppException invalid(String message) {
        return new AppException(ErrorCode.VAL_INVALID_INPUT, message);
    }
}
