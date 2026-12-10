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
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TimesheetDraftService {
    private final UserShiftScheduleRepository scheduleRepository;
    private final AttendanceRepository attendanceRepository;
    private final UserRepository userRepository;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    private record ShiftKey(Long userId, LocalDate date, Long shiftId) { }

    /** Read-only operational preview; it does not create a payroll snapshot. */
    @Transactional(readOnly = true)
    public TimesheetDepartmentDraftDTO preview(TimesheetPeriod period, Long departmentId) {
        YearMonth target = YearMonth.of(period.getYear(), period.getMonth());
        LocalDate first = target.atDay(1);
        LocalDate last = target.atEndOfMonth();
        LocalDate asOf = LocalDate.now().isBefore(last) ? LocalDate.now() : last;
        List<UserShiftSchedule> schedules = scheduleRepository
                .findByScheduleDateBetween(Date.valueOf(first), Date.valueOf(last)).stream()
                .filter(schedule -> departmentId.equals(schedule.getDepartment() != null
                        ? schedule.getDepartment().getId() : schedule.getUser().getDepartmentId()))
                .toList();
        Set<Long> userIds = new LinkedHashSet<>();
        schedules.forEach(schedule -> userIds.add(schedule.getUser().getId()));
        userRepository.findAll().stream().filter(user -> departmentId.equals(user.getDepartmentId()))
                .forEach(user -> userIds.add(user.getId()));
        List<Attendance> attendanceRows = userIds.isEmpty() ? List.of() : attendanceRepository
                .findByDateBetweenAndUserIdIn(Date.valueOf(first), Date.valueOf(last), userIds);
        Set<ShiftKey> scheduledKeys = schedules.stream()
                .map(schedule -> new ShiftKey(schedule.getUser().getId(),
                        schedule.getScheduleDate().toLocalDate(), schedule.getShift().getId()))
                .collect(Collectors.toSet());
        Set<ShiftKey> approvedOtKeys = new LinkedHashSet<>();
        if (employeeRequestRepository != null && !userIds.isEmpty()) {
            List<EmployeeRequest> otRequests = employeeRequestRepository.findOverlappingPeriod(
                    List.of(EmployeeRequestType.OVERTIME), Date.valueOf(first), Date.valueOf(last));
            for (EmployeeRequest ot : otRequests) {
                if (ot.getStatus() != ApprovalStatus.APPROVED || ot.getUser() == null
                        || !userIds.contains(ot.getUser().getId()) || ot.getStartDate() == null) {
                    continue;
                }
                Long otShiftId = EmployeeRequestPayload.parseLeave(ot.getPayloadJson()).otShiftId();
                if (otShiftId != null) {
                    approvedOtKeys.add(new ShiftKey(ot.getUser().getId(),
                            ot.getStartDate().toLocalDate(), otShiftId));
                }
            }
        }
        long unmatched = attendanceRows.stream()
                .filter(item -> departmentId.equals(item.getUser().getDepartmentId()))
                .filter(item -> {
                    if (item.getShift() == null || item.getDate() == null) return true;
                    ShiftKey key = new ShiftKey(item.getUser().getId(), item.getDate().toLocalDate(), item.getShift().getId());
                    return !scheduledKeys.contains(key) && !approvedOtKeys.contains(key);
                })
                .count();
        Map<ShiftKey, Attendance> attendance = attendanceRows.stream()
                .filter(item -> item.getShift() != null)
                .collect(Collectors.toMap(item -> new ShiftKey(item.getUser().getId(),
                        item.getDate().toLocalDate(), item.getShift().getId()), Function.identity(),
                        (firstMatch, ignored) -> firstMatch));

        long scheduledMinutes = 0;
        long recordedMinutes = 0;
        long overtimeMinutes = 0;
        long recorded = 0;
        long approvedLeave = 0;
        long absent = 0;
        long unresolved = 0;
        for (UserShiftSchedule schedule : schedules) {
            scheduledMinutes += plannedMinutes(schedule.getShift());
            LocalDate date = schedule.getScheduleDate().toLocalDate();
            if (date.isAfter(asOf)) continue;
            Attendance item = attendance.get(new ShiftKey(schedule.getUser().getId(), date,
                    schedule.getShift().getId()));
            if (item == null) { unresolved++; continue; }
            if (item.getStatus() == AttendanceStatus.APPROVED_LEAVE) { approvedLeave++; continue; }
            if (item.getStatus() == AttendanceStatus.ABSENT) { absent++; continue; }
            if (item.getStatus() == AttendanceStatus.PENDING_REMOTE
                    || item.getStatus() == AttendanceStatus.REJECTED
                    || item.getStatus() == AttendanceStatus.FORGOT_CHECKOUT
                    || item.getCheckOutTime() == null || item.getWorkedMinutes() == null
                    || item.getWorkedMinutes() < 0) {
                unresolved++;
                continue;
            }
            recorded++;
            recordedMinutes += item.getWorkedMinutes();
            overtimeMinutes += Math.max(0, item.getOvertimeMinutes() == null ? 0 : item.getOvertimeMinutes());
        }
        for (ShiftKey otKey : approvedOtKeys) {
            if (scheduledKeys.contains(otKey) || otKey.date().isAfter(asOf)) continue;
            Attendance otItem = attendance.get(otKey);
            if (otItem != null && otItem.getCheckOutTime() != null
                    && otItem.getWorkedMinutes() != null && otItem.getWorkedMinutes() >= 0
                    && otItem.getStatus() != AttendanceStatus.PENDING_REMOTE
                    && otItem.getStatus() != AttendanceStatus.REJECTED
                    && otItem.getStatus() != AttendanceStatus.FORGOT_CHECKOUT) {
                overtimeMinutes += Math.max(0, otItem.getOvertimeMinutes() == null ? 0 : otItem.getOvertimeMinutes());
            }
        }
        return new TimesheetDepartmentDraftDTO(period.getId(), period.getCurrentRevision(), departmentId,
                asOf, false, schedules.size(), recorded, approvedLeave, absent, unresolved, unmatched,
                hours(scheduledMinutes), hours(recordedMinutes), hours(overtimeMinutes));
    }

    private long plannedMinutes(Shift shift) {
        if (shift == null || shift.getStartTime() == null || shift.getEndTime() == null) return 0;
        long duration = Duration.between(shift.getStartTime(), shift.getEndTime()).toMinutes();
        if (duration <= 0) duration += 24 * 60;
        long breakMinutes = shift.getBreakDurationMinutes() == null ? 0 : shift.getBreakDurationMinutes();
        if (shift.getBreakStartTime() != null && shift.getBreakEndTime() != null) {
            breakMinutes = Duration.between(shift.getBreakStartTime(), shift.getBreakEndTime()).toMinutes();
            if (breakMinutes < 0) breakMinutes += 24 * 60;
        }
        return Math.max(0, duration - breakMinutes);
    }

    private BigDecimal hours(long minutes) {
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }
}
