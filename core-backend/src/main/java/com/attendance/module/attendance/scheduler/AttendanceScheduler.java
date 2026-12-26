package com.attendance.module.attendance.scheduler;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.TimesheetPeriodStatus;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.service.workday.ResolvedWorkday;
import com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.attendance.module.system.recovery.RecoveryTask;
import com.attendance.module.system.service.EmailService;
import com.attendance.module.workday.domain.model.ReconciliationDecision;
import com.attendance.module.workday.domain.policy.DayReconciliationPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Chốt công cuối ngày (23:00) và phục hồi bù dữ liệu vắng mặt / quên Check-out trên nền
 * khi server khởi động lại sau sự cố hoặc tắt máy.
 */
@Slf4j
@Component
@Order(50)
@RequiredArgsConstructor
public class AttendanceScheduler implements RecoveryTask {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final LocalTime DAILY_CUTOFF_TIME = LocalTime.of(23, 0);

    private final UserRepository userRepository;
    private final AttendanceRepository attendanceRepository;
    private final EmailService emailService;
    private final UserShiftScheduleRepository scheduleRepository;

    @Autowired(required = false)
    private WorkdayResolutionCoordinator workdayResolutionCoordinator;

    @Autowired(required = false)
    private TimesheetPeriodRepository timesheetPeriodRepository;

    private final DayReconciliationPolicy dayReconciliationPolicy = new DayReconciliationPolicy();

    @Override
    public String taskName() {
        return "attendance-reconciliation";
    }

    /**
     * Phục hồi bù trên nền sau khi server khởi động lại:
     * 1. Quét bù ABSENT từ đầu tháng (hoặc tháng trước nếu chưa khóa) đến hôm qua;
     *    nếu khởi động lại SAU 23:00 (đã trượt mốc cron cuối ngày) thì quét luôn cả ngày hôm nay.
     * 2. Chốt mọi ca quên Check-out quá hạn (gồm cả ca ngày hôm nay nếu đã sau 23:00), không spam email.
     */
    @Override
    @Transactional
    public void recover() {
        recoverAt(LocalDateTime.now());
    }

    @Transactional
    public void recoverAt(LocalDateTime now) {
        LocalDateTime refNow = now != null ? now : LocalDateTime.now();
        LocalDate today = refNow.toLocalDate();
        boolean pastDailyCutoff = !refNow.toLocalTime().isBefore(DAILY_CUTOFF_TIME);
        LocalDate end = pastDailyCutoff ? today : today.minusDays(1);

        LocalDate start = today.withDayOfMonth(1);
        LocalDate prevMonthStart = today.minusMonths(1).withDayOfMonth(1);
        if (!isTimesheetPeriodLocked(prevMonthStart)) {
            start = prevMonthStart;
        }
        int absentsCreated = reconcileAbsencesInRange(start, end, false);
        int closedForgot = sweepOverdueForgotCheckouts(pastDailyCutoff, false);
        log.info("[ATTENDANCE_RECOVERY] Đã bù {} bản ghi ABSENT (từ {} đến {}, pastCutoff={}) và chốt {} ca quên Check-out.",
                absentsCreated, start, end, pastDailyCutoff, closedForgot);
    }

    @Scheduled(cron = "${attendance.scheduler.cron:0 0 23 * * *}")
    @Transactional
    public void autoCheckDailyAttendance() {
        LocalDate today = LocalDate.now();
        int yesterdayBackfilled = reconcileAbsenceForDate(today.minusDays(1), false);
        int absentsCreated = reconcileAbsenceForDate(today, true);
        int closedForgot = sweepOverdueForgotCheckouts(true, true);
        log.info("[ATTENDANCE_CRON] Ngày {}: bù hôm qua={} ABSENT, hôm nay={} ABSENT và chốt {} ca quên Check-out.",
                today, yesterdayBackfilled, absentsCreated, closedForgot);
    }

    @Transactional
    public int reconcileAbsencesInRange(LocalDate from, LocalDate to, boolean sendEmail) {
        if (from == null || to == null || to.isBefore(from)) {
            return 0;
        }
        int totalCreated = 0;
        LocalDate cur = from;
        while (!cur.isAfter(to)) {
            totalCreated += reconcileAbsenceForDate(cur, sendEmail);
            cur = cur.plusDays(1);
        }
        return totalCreated;
    }

    /**
     * Đối soát & sinh bù ABSENT cho 1 ngày cụ thể (idempotent):
     * - Bỏ qua nếu kỳ chấm công đã LOCKED/ARCHIVED.
     * - Dùng duy nhất {@link WorkdayResolutionCoordinator} để tự loại trừ ngày lễ, cuối tuần, nghỉ hoán đổi và APPROVED_LEAVE.
     */
    @Transactional
    public int reconcileAbsenceForDate(LocalDate targetDate, boolean sendEmail) {
        if (targetDate == null || isTimesheetPeriodLocked(targetDate)) {
            return 0;
        }
        Date sqlDate = Date.valueOf(targetDate);
        List<User> allUsers = userRepository.findAll();
        List<Attendance> existingAttendances = attendanceRepository.findByDate(sqlDate);
        List<Attendance> toSave = new ArrayList<>();
        String dateStr = targetDate.format(DATE_FMT);

        for (User user : allUsers) {
            if (user.getStatus() != AccountStatus.ACTIVE) {
                continue;
            }

            if (workdayResolutionCoordinator != null) {
                ResolvedWorkday resolved = workdayResolutionCoordinator.resolveDay(user, targetDate);
                if (resolved != null && (!resolved.isWorkingDay() || resolved.isDayOff())) {
                    continue;
                }
            }

            LocalDate todayLocal = LocalDate.now();
            var schedules = scheduleRepository.findByUserIdAndScheduleDateOrderByShiftStartTimeAsc(user.getId(), sqlDate);
            for (var schedule : schedules) {
                Shift shift = schedule.getShift();
                if (shift == null || (shift.getEndTime() != null && shift.getStartTime() != null
                        && shift.getEndTime().isBefore(shift.getStartTime()))) {
                    continue;
                }
                Attendance existing = existingAttendances.stream()
                        .filter(a -> a.getUser() != null && user.getId().equals(a.getUser().getId())
                                && a.getShift() != null && shift.getId().equals(a.getShift().getId()))
                        .findFirst()
                        .orElse(null);
                ReconciliationDecision decision = dayReconciliationPolicy.decideAbsence(
                        existing != null ? existing.getStatus() : null, targetDate, todayLocal);
                if (decision == ReconciliationDecision.NONE) {
                    continue;
                }
                if (decision == ReconciliationDecision.CONVERT_REJECTED_TO_ABSENT && existing != null) {
                    existing.setCheckInTime(null);
                    existing.setCheckOutTime(null);
                    existing.setWorkedMinutes(0);
                    existing.setOvertimeMinutes(0);
                    existing.setStatus(AttendanceStatus.ABSENT);
                    existing.setNote("Hệ thống tự động chốt vắng mặt do yêu cầu từ xa bị từ chối và không chấm công lại trong ngày.");
                    toSave.add(existing);
                } else {
                    toSave.add(Attendance.builder()
                            .user(user)
                            .shift(shift)
                            .date(sqlDate)
                            .status(AttendanceStatus.ABSENT)
                            .note("Hệ thống ghi nhận vắng mặt cho ca đã phân công.")
                            .build());
                }
                if (sendEmail && emailService != null) {
                    try {
                        emailService.sendAbsenceWarningEmail(user.getEmail(), user.getFullName(), dateStr);
                    } catch (Exception e) {
                        log.warn("[ATTENDANCE] Không gửi được email cảnh báo vắng mặt cho {}: {}",
                                user.getFullName(), e.getMessage());
                    }
                }
            }
        }

        if (!toSave.isEmpty()) {
            attendanceRepository.saveAll(toSave);
        }
        return toSave.size();
    }

    /**
     * Quét và chốt FORGOT_CHECKOUT cho TẤT CẢ nhân sự (bao gồm cả Admin & Giám đốc) đang có ca mở quá hạn.
     */
    @Transactional
    public int sweepOverdueForgotCheckouts(boolean includeTodayDayShifts) {
        return sweepOverdueForgotCheckouts(includeTodayDayShifts, includeTodayDayShifts);
    }

    @Transactional
    public int sweepOverdueForgotCheckouts(boolean includeTodayDayShifts, boolean sendEmail) {
        LocalDateTime now = LocalDateTime.now();

        List<User> allUsers = userRepository.findAll();
        List<Attendance> toClose = new ArrayList<>();

        for (User user : allUsers) {
            List<Attendance> activeCheckIns = attendanceRepository.findAllActiveCheckInsForCheckOut(user.getId());
            if (activeCheckIns == null || activeCheckIns.isEmpty()) continue;

            for (Attendance active : activeCheckIns) {
                if (active.getStatus() == AttendanceStatus.APPROVED_LEAVE || active.getDate() == null) continue;

                LocalDate activeDate = active.getDate().toLocalDate();
                if (isTimesheetPeriodLocked(activeDate)) continue;

                Shift shift = active.getShift();
                boolean isOvernight = shift != null && shift.getStartTime() != null && shift.getEndTime() != null
                        && shift.getEndTime().isBefore(shift.getStartTime());
                if (!dayReconciliationPolicy.shouldCloseForgotCheckout(
                        active.getStatus(), activeDate, isOvernight,
                        shift != null ? shift.getEndTime() : null, now, includeTodayDayShifts)) {
                    continue;
                }

                active.setStatus(AttendanceStatus.FORGOT_CHECKOUT);
                active.setNote("Hệ thống tự động chốt ca do nhân viên quên Check-out cuối ca.");
                toClose.add(active);

                if (sendEmail && emailService != null) {
                    try {
                        emailService.sendForgotCheckOutEmail(
                                user.getEmail(), user.getFullName(), activeDate.format(DATE_FMT));
                    } catch (Exception e) {
                        log.warn("[ATTENDANCE] Đã chốt FORGOT_CHECKOUT nhưng lỗi gửi email cho {}: {}",
                                user.getFullName(), e.getMessage());
                    }
                }
            }
        }

        if (!toClose.isEmpty()) {
            attendanceRepository.saveAll(toClose);
        }
        return toClose.size();
    }

    private boolean isTimesheetPeriodLocked(LocalDate date) {
        if (timesheetPeriodRepository == null) return false;
        TimesheetPeriod period = timesheetPeriodRepository
                .findByMonthAndYear(date.getMonthValue(), date.getYear())
                .orElse(null);
        return period != null && period.getStatus() != null
                && (period.getStatus() == TimesheetPeriodStatus.LOCKED
                    || period.getStatus() == TimesheetPeriodStatus.ARCHIVED);
    }
}
