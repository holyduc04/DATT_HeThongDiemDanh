package com.attendance.module.schedule.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.WorkScheduleMode;
import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Tự động phân ca hành chính mặc định ({@code CA_HANH_CHINH}) thành bản ghi thật
 * trong {@code user_shift_schedules} thay vì tạo ca ảo lúc đọc.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultShiftScheduleService {

    public static final String DEFAULT_SHIFT_CODE = "CA_HANH_CHINH";
    public static final String AUTO_NOTE = "Tự động phân ca hành chính mặc định";

    private final UserRepository userRepository;
    private final ShiftRepository shiftRepository;
    private final UserShiftScheduleRepository userShiftScheduleRepository;
    private final WorkingDayService workingDayService;
    private final EmploymentProfileRepository employmentProfileRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    private record DateRange(LocalDate from, LocalDate to) {}

    public Optional<Shift> resolveDefaultShift() {
        Optional<Shift> standard = shiftRepository.findByShiftCode(DEFAULT_SHIFT_CODE)
                .filter(s -> s.getStatus() == null || s.getStatus() == AccountStatus.ACTIVE);
        if (standard.isPresent()) {
            return standard;
        }
        return shiftRepository.findAll().stream()
                .filter(s -> s.getStatus() == AccountStatus.ACTIVE)
                .findFirst();
    }

    @Transactional
    public int assignDefaultShiftsForUser(Long userId, Long assignedByUserId, LocalDate fromDate, LocalDate toDate) {
        if (userId == null || fromDate == null || toDate == null || toDate.isBefore(fromDate)) {
            return 0;
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null || user.getStatus() == AccountStatus.INACTIVE || isRotatingRosterUser(userId)) {
            return 0;
        }
        DateRange range = clampToEmploymentPeriod(userId, fromDate, toDate);
        if (range == null) {
            return 0;
        }
        Shift defaultShift = resolveDefaultShift().orElse(null);
        if (defaultShift == null) {
            log.warn("Không tìm thấy ca mặc định {} trong bảng shifts; bỏ qua phân ca userId={}", DEFAULT_SHIFT_CODE, userId);
            return 0;
        }

        User assignedBy = assignedByUserId != null
                ? userRepository.findById(assignedByUserId).orElse(null)
                : null;

        List<UserShiftSchedule> existing = userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                userId, Date.valueOf(range.from()), Date.valueOf(range.to()));
        Set<LocalDate> existingDates = new HashSet<>();
        if (existing != null) {
            for (UserShiftSchedule row : existing) {
                if (row.getScheduleDate() != null) {
                    existingDates.add(row.getScheduleDate().toLocalDate());
                }
            }
        }

        List<UserShiftSchedule> toCreate = new ArrayList<>();
        LocalDate cur = range.from();
        while (!cur.isAfter(range.to())) {
            boolean shouldAssignOnDate = effectiveDayRuleService != null
                    ? effectiveDayRuleService.resolve(user, cur, defaultShift).isWorkingDay()
                    : (workingDayService.isWorkingDay(cur) && workingDayService.findActiveHoliday(cur).isEmpty());
            if (!existingDates.contains(cur) && shouldAssignOnDate) {
                toCreate.add(UserShiftSchedule.builder()
                        .user(user)
                        .shift(defaultShift)
                        .department(user.getDepartmentEntity())
                        .scheduleDate(Date.valueOf(cur))
                        .assignedBy(assignedBy)
                        .note(AUTO_NOTE)
                        .build());
            }
            cur = cur.plusDays(1);
        }

        if (toCreate.isEmpty()) {
            return 0;
        }

        int saved = 0;
        try {
            saved = userShiftScheduleRepository.saveAll(toCreate).size();
        } catch (DataIntegrityViolationException ex) {
            for (UserShiftSchedule item : toCreate) {
                try {
                    userShiftScheduleRepository.save(item);
                    saved++;
                } catch (DataIntegrityViolationException ignored) {
                    // Đồng thời ghi trùng ngày/ca -> bỏ qua an toàn
                }
            }
        }
        log.info("Đã tự động phân {} ca '{}' cho userId={} ({} -> {})",
                saved, defaultShift.getShiftCode(), userId, range.from(), range.to());
        return saved;
    }

    public int ensureDefaultShiftsForActiveUsers(LocalDate fromDate, LocalDate toDate) {
        if (fromDate == null || toDate == null || toDate.isBefore(fromDate)) {
            return 0;
        }
        if (resolveDefaultShift().isEmpty()) {
            log.warn("Bỏ qua seed lịch mặc định ({} -> {}) do chưa có ca {}", fromDate, toDate, DEFAULT_SHIFT_CODE);
            return 0;
        }

        int totalCreated = 0;
        int usersAssigned = 0;
        List<User> allUsers = userRepository.findAll();
        for (User user : allUsers) {
            if (user.getId() == null || user.getStatus() == AccountStatus.INACTIVE) {
                continue;
            }
            DateRange range = clampToEmploymentPeriod(user.getId(), fromDate, toDate);
            if (range == null) {
                continue;
            }
            List<UserShiftSchedule> existing = userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                    user.getId(), Date.valueOf(range.from()), Date.valueOf(range.to()));
            if (existing != null && !existing.isEmpty()) {
                continue;
            }
            int created = assignDefaultShiftsForUser(user.getId(), null, range.from(), range.to());
            if (created > 0) {
                totalCreated += created;
                usersAssigned++;
            }
        }
        log.info("Hoàn tất đồng bộ phân ca mặc định ({} -> {}): {} nhân viên được gán mới, tổng {} ca.",
                fromDate, toDate, usersAssigned, totalCreated);
        return totalCreated;
    }

    @Async("scheduleAsyncExecutor")
    public void assignDefaultShiftsForNewUserAsync(Long userId, Long assignedByUserId) {
        try {
            EmploymentProfile profile = employmentProfileRepository == null
                    ? null
                    : employmentProfileRepository.findByUserId(userId).orElse(null);
            LocalDate today = LocalDate.now();
            LocalDate from = (profile != null && profile.getStartDate() != null)
                    ? profile.getStartDate()
                    : today;
            LocalDate defaultHorizonEnd = YearMonth.from(today).plusMonths(1).atEndOfMonth();
            LocalDate startHorizonEnd = YearMonth.from(from).plusMonths(1).atEndOfMonth();
            LocalDate to = startHorizonEnd.isAfter(defaultHorizonEnd) ? startHorizonEnd : defaultHorizonEnd;
            assignDefaultShiftsForUser(userId, assignedByUserId, from, to);
        } catch (Exception ex) {
            log.error("Lỗi phân ca bất đồng bộ cho nhân viên mới userId={}: {}", userId, ex.getMessage(), ex);
        }
    }

    private boolean isRotatingRosterUser(Long userId) {
        if (userId == null || employmentProfileRepository == null) {
            return false;
        }
        return employmentProfileRepository.findByUserId(userId)
                .map(EmploymentProfile::getWorkScheduleMode)
                .orElse(WorkScheduleMode.STANDARD_FIXED) == WorkScheduleMode.ROTATING_ROSTER;
    }

    private DateRange clampToEmploymentPeriod(Long userId, LocalDate fromDate, LocalDate toDate) {
        EmploymentProfile profile = employmentProfileRepository == null
                ? null
                : employmentProfileRepository.findByUserId(userId).orElse(null);
        LocalDate effectiveFrom = (profile != null && profile.getStartDate() != null && fromDate.isBefore(profile.getStartDate()))
                ? profile.getStartDate()
                : fromDate;
        LocalDate effectiveTo = (profile != null && profile.getEndDate() != null && toDate.isAfter(profile.getEndDate()))
                ? profile.getEndDate()
                : toDate;
        return effectiveTo.isBefore(effectiveFrom) ? null : new DateRange(effectiveFrom, effectiveTo);
    }

    /**
     * Bổ sung ca hành chính mặc định cho toàn bộ nhân viên đang hoạt động (trong khoảng [startDate, endDate])
     * chưa có ca vào một ngày cụ thể (ví dụ ngày đi làm bù COMPENSATORY_WORKDAY hoặc ngày làm việc được khôi phục).
     */
    @Transactional
    public int assignDefaultShiftForActiveUsersOnDate(LocalDate date, Long assignedByUserId) {
        if (date == null) {
            return 0;
        }
        Shift defaultShift = resolveDefaultShift().orElse(null);
        if (defaultShift == null) {
            return 0;
        }
        User assignedBy = assignedByUserId != null
                ? userRepository.findById(assignedByUserId).orElse(null)
                : null;
        Date sqlDate = Date.valueOf(date);
        List<User> allUsers = userRepository.findAll();
        int totalCreated = 0;
        for (User user : allUsers) {
            if (user.getId() == null || user.getStatus() == AccountStatus.INACTIVE || isRotatingRosterUser(user.getId())) {
                continue;
            }
            if (clampToEmploymentPeriod(user.getId(), date, date) == null) {
                continue;
            }
            if (effectiveDayRuleService != null && !effectiveDayRuleService.resolve(user, date, defaultShift).isWorkingDay()) {
                continue;
            }
            List<UserShiftSchedule> existing = userShiftScheduleRepository.findByUserIdAndScheduleDateBetween(
                    user.getId(), sqlDate, sqlDate);
            if (existing != null && !existing.isEmpty()) {
                continue;
            }
            try {
                userShiftScheduleRepository.save(UserShiftSchedule.builder()
                        .user(user)
                        .shift(defaultShift)
                        .department(user.getDepartmentEntity())
                        .scheduleDate(sqlDate)
                        .assignedBy(assignedBy)
                        .note(AUTO_NOTE)
                        .build());
                totalCreated++;
            } catch (DataIntegrityViolationException ignored) {
                // Trùng ca do đồng thời ghi -> bỏ qua an toàn
            }
        }
        return totalCreated;
    }

    @Async("scheduleAsyncExecutor")
    public void ensureDefaultShiftsForActiveUsersAsync(LocalDate fromDate, LocalDate toDate) {
        try {
            ensureDefaultShiftsForActiveUsers(fromDate, toDate);
        } catch (Exception ex) {
            log.error("Lỗi phân ca mặc định bất đồng bộ ({} -> {}): {}", fromDate, toDate, ex.getMessage(), ex);
        }
    }
}
