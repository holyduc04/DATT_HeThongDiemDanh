package com.attendance.module.system.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.service.PublicHolidayService;
import com.attendance.module.leave.service.WorkingDayOverrideService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.schedule.service.DefaultShiftScheduleService;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Điều phối xem trước (preview) và đồng bộ 2 chiều giữa thông báo/lịch ngoại lệ
 * ({@code calendar_exceptions}) với ca làm mặc định ({@code user_shift_schedules})
 * và quỹ phép năm ({@code leave_request_days}), có chốt chặn kỳ công đã khóa.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnnouncementScheduleSyncService {

    private static final int MAX_RECOMMENDED_HOLIDAY_SPAN_DAYS = 15;
    private static final int MAX_RECOMMENDED_YEAR_DISTANCE = 2;

    private final CalendarExceptionRepository calendarExceptionRepository;
    private final JdbcTemplate jdbc;

    @Autowired(required = false)
    private PublicHolidayService publicHolidayService;

    @Autowired(required = false)
    private WorkingDayOverrideService workingDayOverrideService;

    @Autowired(required = false)
    private LeaveRequestDayRepository leaveRequestDayRepository;

    @Autowired(required = false)
    private DefaultShiftScheduleService defaultShiftScheduleService;

    @Autowired(required = false)
    private WorkingDayService workingDayService;

    /**
     * Xem trước tác động đồng bộ lịch (read-only, không ghi DB) để người dùng kiểm tra
     * trước khi xác nhận lưu thông báo.
     */
    @Transactional(readOnly = true)
    public PolicyDTO.ScheduleSyncSummary preview(PolicyDTO.ScheduleSyncPreviewRequest req) {
        PolicyDTO.ScheduleSyncSummary summary = new PolicyDTO.ScheduleSyncSummary();
        List<String> warnings = new ArrayList<>();
        if (req == null) {
            return summary;
        }

        boolean eligible = (req.getVisibility() == null || req.getVisibility() == PolicyVisibility.PUBLIC)
                && req.getDepartmentId() == null;
        summary.setEligibleForCompanySync(eligible);
        if (!eligible) {
            warnings.add("Thông báo ở chế độ nội bộ/theo phòng ban sẽ chỉ lưu văn bản, không tự động đồng bộ lịch nghỉ toàn công ty.");
            summary.setWarnings(warnings);
            return summary;
        }

        List<PolicyDTO.HolidayItem> holidays = Boolean.TRUE.equals(req.getSyncHolidays()) && req.getHolidays() != null
                ? req.getHolidays().stream().filter(h -> h != null && h.getStartDate() != null).toList()
                : List.of();
        List<PolicyDTO.WorkingDayOverrideItem> rawOverrides = Boolean.TRUE.equals(req.getSyncWorkingDayOverrides()) && req.getWorkingDayOverrides() != null
                ? req.getWorkingDayOverrides().stream().filter(Objects::nonNull).toList()
                : List.of();
        long missingDateOverrides = rawOverrides.stream().filter(o -> o.getWorkDate() == null).count();
        if (missingDateOverrides > 0) {
            warnings.add("Có " + missingDateOverrides + " quy tắc điều chỉnh lịch chưa điền ngày áp dụng — vui lòng chọn Từ ngày / Đến ngày trước khi ban hành.");
        }
        List<PolicyDTO.WorkingDayOverrideItem> overrides = rawOverrides.stream()
                .filter(o -> o.getWorkDate() != null)
                .toList();

        Set<LocalDate> holidayDates = expandHolidayDates(holidays, warnings);
        Set<LocalDate> compOffDates = new LinkedHashSet<>();
        Set<LocalDate> compWorkdayDates = new LinkedHashSet<>();
        for (PolicyDTO.WorkingDayOverrideItem o : overrides) {
            LocalDate start = o.getWorkDate();
            LocalDate end = o.getEndDate() != null && !o.getEndDate().isBefore(start) ? o.getEndDate() : start;
            Set<LocalDate> span = expandRange(start, end);
            if (Boolean.FALSE.equals(o.getIsWorkingDay())) {
                compOffDates.addAll(span);
            } else {
                compWorkdayDates.addAll(span);
            }
        }

        for (LocalDate conflict : intersect(holidayDates, compWorkdayDates)) {
            warnings.add("Mâu thuẫn: ngày " + conflict + " vừa nằm trong Nghỉ lễ vừa nằm trong Đi làm bù. Vui lòng xóa 1 trong 2 trước khi lưu.");
        }

        summary.setHolidayRangesSynced(holidays.size());
        summary.setHolidayDaysCount(holidayDates.size());
        summary.setCompensatoryOffCount(compOffDates.size());
        summary.setCompensatoryWorkdayCount(compWorkdayDates.size());

        Set<LocalDate> nonWorkingDates = new LinkedHashSet<>(holidayDates);
        nonWorkingDates.addAll(compOffDates);

        Set<LocalDate> allDates = new LinkedHashSet<>(nonWorkingDates);
        allDates.addAll(compWorkdayDates);
        List<LocalDate> lockedDates = findLockedDates(allDates);
        summary.setLockedPeriodDates(lockedDates);
        if (!lockedDates.isEmpty()) {
            warnings.add("Có " + lockedDates.size() + " ngày thuộc kỳ công đã khóa (" + lockedDates.get(0)
                    + "...); hệ thống sẽ không tự sửa ca làm hoặc quỹ phép của kỳ đã khóa.");
        }

        Set<LocalDate> lockedSet = new LinkedHashSet<>(lockedDates);
        int autoToRemove = 0;
        int manualConflicts = 0;
        int leaveExemptions = 0;
        for (LocalDate d : nonWorkingDates) {
            if (lockedSet.contains(d)) continue;
            autoToRemove += countRemovableAutoShifts(d);
            manualConflicts += countManualShifts(d);
            leaveExemptions += countActiveLeaveDays(d);
        }

        int autoToCreate = 0;
        for (LocalDate d : compWorkdayDates) {
            if (lockedSet.contains(d)) continue;
            autoToCreate += countMissingActiveUserShifts(d);
        }

        summary.setAutoShiftsRemoved(autoToRemove);
        summary.setManualShiftConflicts(manualConflicts);
        summary.setLeaveDaysExempted(leaveExemptions);
        summary.setAutoShiftsCreated(autoToCreate);

        if (manualConflicts > 0) {
            warnings.add("Phát hiện " + manualConflicts + " ca phân công thủ công (ca trực) trùng ngày nghỉ; các ca thủ công này sẽ được giữ nguyên.");
        }

        summary.setWarnings(warnings);
        return summary;
    }

    /**
     * Đồng bộ danh sách lịch đã được người dùng xác nhận từ Thông báo sang {@code calendar_exceptions},
     * đồng thời dọn/bù ca mặc định và hoàn phép trùng cho các kỳ công chưa khóa.
     * Tuyệt đối KHÔNG tự parse ngầm văn bản để tránh rãi ngày linh tinh vào {@code PUBLIC_HOLIDAY}.
     */
    @Transactional
    public PolicyDTO.ScheduleSyncSummary syncReviewedAnnouncement(Policy saved, PolicyDTO.Request request, User actor) {
        PolicyDTO.ScheduleSyncSummary summary = new PolicyDTO.ScheduleSyncSummary();
        List<String> warnings = new ArrayList<>();
        if (saved == null || saved.getId() == null || !Boolean.TRUE.equals(saved.getIsActive())) {
            return summary;
        }

        boolean wantsHolidaySync = Boolean.TRUE.equals(request.getSyncHolidays());
        boolean wantsOverrideSync = Boolean.TRUE.equals(request.getSyncWorkingDayOverrides());

        boolean eligible = saved.getVisibility() == PolicyVisibility.PUBLIC && saved.getDepartment() == null;
        summary.setEligibleForCompanySync(eligible);
        if (!eligible) {
            if (wantsHolidaySync || wantsOverrideSync) {
                warnings.add("Thông báo nội bộ/theo phòng ban không được đồng bộ thành lịch nghỉ toàn công ty.");
                summary.setWarnings(warnings);
            }
            return summary;
        }

        List<PolicyDTO.HolidayItem> holidays = wantsHolidaySync && request.getHolidays() != null
                ? request.getHolidays().stream().filter(h -> h != null && h.getStartDate() != null).toList()
                : List.of();
        if (wantsOverrideSync && request.getWorkingDayOverrides() != null
                && request.getWorkingDayOverrides().stream().anyMatch(o -> o != null && o.getWorkDate() == null)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Có quy tắc điều chỉnh lịch chưa điền ngày áp dụng (workDate) — vui lòng bổ sung trước khi ban hành");
        }
        List<PolicyDTO.WorkingDayOverrideItem> overrides = wantsOverrideSync && request.getWorkingDayOverrides() != null
                ? request.getWorkingDayOverrides().stream().filter(o -> o != null && o.getWorkDate() != null).toList()
                : List.of();

        // Validate chéo trước khi ghi DB
        validateNoConflicts(holidays, overrides);

        // Chụp lại tập ngày cũ gắn với source_policy_id để tính phần chênh khi UPDATE
        Set<LocalDate> prevHolidayDates = collectExistingDates(saved.getId(), List.of(CalendarExceptionDayType.PUBLIC_HOLIDAY));
        Set<LocalDate> prevCompOffDates = collectExistingDates(saved.getId(), List.of(CalendarExceptionDayType.COMPENSATORY_OFF));
        Set<LocalDate> prevCompWorkdayDates = collectExistingDates(saved.getId(), List.of(CalendarExceptionDayType.COMPENSATORY_WORKDAY));

        Set<LocalDate> newHolidayDates = prevHolidayDates;
        if (wantsHolidaySync && publicHolidayService != null) {
            List<PublicHolidayService.ReviewedHolidayItem> items = holidays.stream()
                    .map(h -> new PublicHolidayService.ReviewedHolidayItem(
                            h.getHolidayName(),
                            h.getStartDate(),
                            h.getEndDate() != null ? h.getEndDate() : h.getStartDate(),
                            h.getPayMultiplier()))
                    .toList();
            publicHolidayService.syncReviewedHolidays(saved.getId(), true, items);
            newHolidayDates = expandHolidayDates(holidays, warnings);
            summary.setHolidayRangesSynced(holidays.size());
            summary.setHolidayDaysCount(newHolidayDates.size());
        }

        Set<LocalDate> newCompOffDates = prevCompOffDates;
        Set<LocalDate> newCompWorkdayDates = prevCompWorkdayDates;
        if (wantsOverrideSync && workingDayOverrideService != null) {
            if (overrides.stream().anyMatch(o -> o == null || o.getWorkDate() == null)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Có quy tắc điều chỉnh lịch chưa điền ngày áp dụng (workDate) — vui lòng bổ sung trước khi ban hành");
            }
            List<WorkingDayOverrideService.OverrideItem> items = overrides.stream()
                    .map(o -> new WorkingDayOverrideService.OverrideItem(
                            o.getWorkDate(),
                            o.getEndDate(),
                            o.getIsWorkingDay(),
                            o.getReason(),
                            o.getBranchId(),
                            o.getDepartmentId(),
                            o.getShiftId(),
                            o.getOverrideStartTime(),
                            o.getOverrideEndTime(),
                            o.getCountsInNominalWorkdays(),
                            o.getExcusePayRate(),
                            o.getExemptAnnualLeave(),
                            o.getOtDayType(),
                            o.getWaiveLate(),
                            o.getWaiveEarlyLeave(),
                            o.getAllowRemoteWithoutGps()))
                    .toList();
            workingDayOverrideService.syncReviewedOverrides(saved.getId(), true, items);
            newCompOffDates = new LinkedHashSet<>();
            newCompWorkdayDates = new LinkedHashSet<>();
            for (PolicyDTO.WorkingDayOverrideItem o : overrides) {
                LocalDate start = o.getWorkDate();
                LocalDate end = o.getEndDate() != null && !o.getEndDate().isBefore(start) ? o.getEndDate() : start;
                Set<LocalDate> span = expandRange(start, end);
                if (Boolean.FALSE.equals(o.getIsWorkingDay())) {
                    newCompOffDates.addAll(span);
                } else {
                    newCompWorkdayDates.addAll(span);
                }
            }
            summary.setCompensatoryOffCount(newCompOffDates.size());
            summary.setCompensatoryWorkdayCount(newCompWorkdayDates.size());
        }

        if (!wantsHolidaySync && !wantsOverrideSync) {
            return summary;
        }

        Set<LocalDate> activeNonWorking = new LinkedHashSet<>(newHolidayDates);
        activeNonWorking.addAll(newCompOffDates);

        Set<LocalDate> removedNonWorking = new LinkedHashSet<>(prevHolidayDates);
        removedNonWorking.addAll(prevCompOffDates);
        removedNonWorking.removeAll(activeNonWorking);

        Set<LocalDate> removedWorkdays = new LinkedHashSet<>(prevCompWorkdayDates);
        removedWorkdays.removeAll(newCompWorkdayDates);

        Long actorId = actor != null ? actor.getId() : null;
        reconcileCalendarEffects(
                newHolidayDates,
                newCompOffDates,
                newCompWorkdayDates,
                removedNonWorking,
                removedWorkdays,
                actorId,
                summary,
                warnings);

        summary.setWarnings(warnings);
        return summary;
    }

    /**
     * Khi ngừng áp dụng một thông báo: giữ nguyên toàn bộ ngày quá khứ và kỳ công đã khóa;
     * chỉ gỡ các {@code calendar_exceptions} thuộc ngày tương lai chưa khóa và hoàn tác ca tự sinh tương ứng.
     */
    @Transactional
    public PolicyDTO.ScheduleSyncSummary rollbackFutureUnlockedOnDeactivate(Policy policy, User actor) {
        PolicyDTO.ScheduleSyncSummary summary = new PolicyDTO.ScheduleSyncSummary();
        List<String> warnings = new ArrayList<>();
        if (policy == null || policy.getId() == null) {
            return summary;
        }
        LocalDate today = LocalDate.now();
        List<CalendarException> linked = calendarExceptionRepository.findBySourcePolicyId(policy.getId());
        if (linked == null || linked.isEmpty()) {
            return summary;
        }

        Set<LocalDate> removedNonWorking = new LinkedHashSet<>();
        Set<LocalDate> removedWorkdays = new LinkedHashSet<>();
        List<CalendarException> toDelete = new ArrayList<>();

        for (CalendarException ex : linked) {
            if (ex.getStartDate() == null || ex.getEndDate() == null) continue;
            // Bảo vệ lịch sử: chỉ gỡ bản ghi hoàn toàn nằm trong tương lai (> hôm nay) và không thuộc kỳ LOCKED
            if (!ex.getStartDate().isAfter(today)) {
                warnings.add("Giữ nguyên lịch sử ngoại lệ '" + ex.getTitle() + "' (" + ex.getStartDate()
                        + " – " + ex.getEndDate() + ") do đã qua hoặc đang áp dụng.");
                continue;
            }
            Set<LocalDate> span = expandRange(ex.getStartDate(), ex.getEndDate());
            if (!findLockedDates(span).isEmpty()) {
                warnings.add("Giữ nguyên ngoại lệ '" + ex.getTitle() + "' do nằm trong kỳ công đã khóa.");
                continue;
            }
            toDelete.add(ex);
            if (ex.isCompensatoryWorkday()) {
                removedWorkdays.addAll(span);
            } else {
                removedNonWorking.addAll(span);
            }
        }

        if (!toDelete.isEmpty()) {
            List<Long> deletedIds = toDelete.stream()
                    .map(CalendarException::getId)
                    .filter(Objects::nonNull)
                    .toList();
            restoreExemptedLeaveDays(deletedIds, warnings);
            calendarExceptionRepository.deleteAll(toDelete);
            reconcileCalendarEffects(
                    Set.of(), Set.of(), Set.of(),
                    removedNonWorking, removedWorkdays,
                    actor != null ? actor.getId() : null,
                    summary, warnings);
        }
        summary.setWarnings(warnings);
        return summary;
    }

    /**
     * Đồng bộ ca làm tự sinh và hoàn phép (Non-Destructive) cho một bản ghi {@code CalendarException}
     * được tạo/sửa thủ công, lọc đúng phạm vi chi nhánh/phòng ban của bản ghi đó.
     */
    @Transactional
    public void reconcileSingleException(CalendarException exception, Long actorId) {
        if (exception == null || exception.getStatus() != AccountStatus.ACTIVE
                || exception.getStartDate() == null || exception.getEndDate() == null) {
            return;
        }
        Set<LocalDate> dates = expandRange(exception.getStartDate(), exception.getEndDate());
        List<LocalDate> lockedDates = findLockedDates(dates);
        Set<LocalDate> lockedSet = new LinkedHashSet<>(lockedDates);
        if (Boolean.TRUE.equals(exception.getExemptAnnualLeave())
                || exception.isPublicHoliday()
                || exception.isCompensatoryOff()) {
            for (LocalDate d : dates) {
                if (lockedSet.contains(d)) continue;
                exemptLeaveDaysOnDate(d, exception);
            }
        }
        if (Boolean.TRUE.equals(exception.getIsWorkingDay()) && defaultShiftScheduleService != null) {
            for (LocalDate d : dates) {
                if (lockedSet.contains(d)) continue;
                defaultShiftScheduleService.assignDefaultShiftForActiveUsersOnDate(d, actorId);
            }
        }
    }

    private void reconcileCalendarEffects(
            Set<LocalDate> holidayDates,
            Set<LocalDate> compOffDates,
            Set<LocalDate> compWorkdayDates,
            Set<LocalDate> removedNonWorkingDates,
            Set<LocalDate> removedWorkdayDates,
            Long actorId,
            PolicyDTO.ScheduleSyncSummary summary,
            List<String> warnings) {

        Set<LocalDate> allDates = new LinkedHashSet<>();
        allDates.addAll(holidayDates);
        allDates.addAll(compOffDates);
        allDates.addAll(compWorkdayDates);
        allDates.addAll(removedNonWorkingDates);
        allDates.addAll(removedWorkdayDates);

        List<LocalDate> lockedDates = findLockedDates(allDates);
        summary.setLockedPeriodDates(lockedDates);
        Set<LocalDate> lockedSet = new LinkedHashSet<>(lockedDates);
        if (!lockedDates.isEmpty()) {
            warnings.add("Bỏ qua cập nhật ca/phép cho " + lockedDates.size() + " ngày thuộc kỳ công đã khóa.");
        }

        int removedAuto = 0;
        int manualConflicts = 0;
        int exemptedLeave = 0;
        int createdAuto = 0;

        for (LocalDate d : holidayDates) {
            if (lockedSet.contains(d)) continue;
            exemptedLeave += exemptLeaveDaysOnDate(d, null);
            manualConflicts += countManualShifts(d);
        }

        for (LocalDate d : compOffDates) {
            if (lockedSet.contains(d)) continue;
            exemptedLeave += exemptLeaveDaysOnDate(d, null);
            manualConflicts += countManualShifts(d);
        }

        if (defaultShiftScheduleService != null) {
            for (LocalDate d : compWorkdayDates) {
                if (lockedSet.contains(d)) continue;
                createdAuto += defaultShiftScheduleService.assignDefaultShiftForActiveUsersOnDate(d, actorId);
            }
        }

        LocalDate today = LocalDate.now();
        for (LocalDate d : removedNonWorkingDates) {
            if (lockedSet.contains(d) || d.isBefore(today)) continue;
            if (defaultShiftScheduleService != null && workingDayService != null
                    && workingDayService.isWorkingDay(d) && workingDayService.findActiveHoliday(d).isEmpty()) {
                createdAuto += defaultShiftScheduleService.assignDefaultShiftForActiveUsersOnDate(d, actorId);
            }
        }

        for (LocalDate d : removedWorkdayDates) {
            if (lockedSet.contains(d) || d.isBefore(today)) continue;
            if (workingDayService == null || !workingDayService.isWorkingDay(d) || workingDayService.findActiveHoliday(d).isPresent()) {
                removedAuto += deleteAutoShiftsWithoutAttendance(d);
            }
        }

        summary.setAutoShiftsRemoved(removedAuto);
        summary.setAutoShiftsCreated(createdAuto);
        summary.setManualShiftConflicts(manualConflicts);
        summary.setLeaveDaysExempted(exemptedLeave);
        if (manualConflicts > 0) {
            warnings.add("Giữ nguyên " + manualConflicts + " ca phân công thủ công trùng ngày nghỉ.");
        }
        log.info("Đồng bộ lịch hoàn tất: lễ={} ngày, hoán đổi={}, làm bù={}, xóaCaTựSinh={}, bùCa={}, hoànPhép={}, caThủCông={}",
                holidayDates.size(), compOffDates.size(), compWorkdayDates.size(),
                removedAuto, createdAuto, exemptedLeave, manualConflicts);
    }

    private void validateNoConflicts(List<PolicyDTO.HolidayItem> holidays, List<PolicyDTO.WorkingDayOverrideItem> overrides) {
        Set<LocalDate> holidayDates = new LinkedHashSet<>();
        for (PolicyDTO.HolidayItem h : holidays) {
            LocalDate start = h.getStartDate();
            LocalDate end = h.getEndDate() != null ? h.getEndDate() : start;
            if (end.isBefore(start)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Ngày kết thúc kỳ nghỉ lễ (" + end + ") không được trước ngày bắt đầu (" + start + ")");
            }
            holidayDates.addAll(expandRange(start, end));
        }
        for (PolicyDTO.WorkingDayOverrideItem o : overrides) {
            if (!Boolean.FALSE.equals(o.getIsWorkingDay()) && holidayDates.contains(o.getWorkDate())) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Ngày " + o.getWorkDate() + " không thể vừa là Ngày nghỉ lễ vừa là Ngày đi làm bù");
            }
        }
    }

    private Set<LocalDate> expandHolidayDates(List<PolicyDTO.HolidayItem> holidays, List<String> warnings) {
        Set<LocalDate> dates = new LinkedHashSet<>();
        int currentYear = LocalDate.now().getYear();
        for (PolicyDTO.HolidayItem h : holidays) {
            LocalDate start = h.getStartDate();
            LocalDate end = h.getEndDate() != null ? h.getEndDate() : start;
            if (end.isBefore(start)) {
                warnings.add("Kỳ nghỉ '" + h.getHolidayName() + "' có ngày kết thúc trước ngày bắt đầu.");
                continue;
            }
            long span = ChronoUnit.DAYS.between(start, end) + 1;
            if (span > MAX_RECOMMENDED_HOLIDAY_SPAN_DAYS) {
                warnings.add("Kỳ nghỉ lễ '" + h.getHolidayName() + "' dài " + span + " ngày (vượt ngưỡng "
                        + MAX_RECOMMENDED_HOLIDAY_SPAN_DAYS + " ngày) — vui lòng kiểm tra kỹ ngày bắt đầu/kết thúc.");
            }
            if (Math.abs(start.getYear() - currentYear) > MAX_RECOMMENDED_YEAR_DISTANCE) {
                warnings.add("Kỳ nghỉ lễ '" + h.getHolidayName() + "' thuộc năm " + start.getYear() + " — vui lòng kiểm tra lại năm.");
            }
            dates.addAll(expandRange(start, end));
        }
        return dates;
    }

    private Set<LocalDate> expandRange(LocalDate start, LocalDate end) {
        Set<LocalDate> dates = new LinkedHashSet<>();
        LocalDate cur = start;
        while (!cur.isAfter(end)) {
            dates.add(cur);
            cur = cur.plusDays(1);
        }
        return dates;
    }

    private Set<LocalDate> collectExistingDates(Long policyId, List<CalendarExceptionDayType> types) {
        Set<LocalDate> result = new LinkedHashSet<>();
        List<CalendarException> rows = calendarExceptionRepository
                .findBySourcePolicyIdAndDayTypeInOrderByStartDateAsc(policyId, types);
        if (rows == null) return result;
        for (CalendarException row : rows) {
            if (row.getStatus() == AccountStatus.ACTIVE && row.getStartDate() != null && row.getEndDate() != null) {
                result.addAll(expandRange(row.getStartDate(), row.getEndDate()));
            }
        }
        return result;
    }

    private List<LocalDate> findLockedDates(Set<LocalDate> dates) {
        if (dates == null || dates.isEmpty()) return List.of();
        List<LocalDate> locked = new ArrayList<>();
        Set<String> checkedMonths = new LinkedHashSet<>();
        Set<String> lockedMonths = new LinkedHashSet<>();
        for (LocalDate d : dates) {
            String key = d.getYear() + "-" + d.getMonthValue();
            if (checkedMonths.add(key)) {
                Integer cnt = jdbc.queryForObject("""
                        SELECT COUNT(*) FROM timesheet_periods
                        WHERE `year` = ? AND `month` = ? AND status = 'LOCKED'
                        """, Integer.class, d.getYear(), d.getMonthValue());
                if (cnt != null && cnt > 0) {
                    lockedMonths.add(key);
                }
            }
            if (lockedMonths.contains(key)) {
                locked.add(d);
            }
        }
        return locked;
    }

    private int countRemovableAutoShifts(LocalDate date) {
        Integer cnt = jdbc.queryForObject("""
                SELECT COUNT(*) FROM user_shift_schedules s
                WHERE s.schedule_date = ?
                  AND s.note = ?
                  AND NOT EXISTS (
                      SELECT 1 FROM attendances a
                      WHERE a.user_id = s.user_id AND a.work_date = s.schedule_date
                  )
                """, Integer.class, Date.valueOf(date), DefaultShiftScheduleService.AUTO_NOTE);
        return cnt != null ? cnt : 0;
    }

    private int deleteAutoShiftsWithoutAttendance(LocalDate date) {
        return jdbc.update("""
                DELETE FROM user_shift_schedules
                WHERE schedule_date = ?
                  AND note = ?
                  AND NOT EXISTS (
                      SELECT 1 FROM attendances a
                      WHERE a.user_id = user_shift_schedules.user_id
                        AND a.work_date = user_shift_schedules.schedule_date
                  )
                """, Date.valueOf(date), DefaultShiftScheduleService.AUTO_NOTE);
    }

    private int countManualShifts(LocalDate date) {
        Integer cnt = jdbc.queryForObject("""
                SELECT COUNT(*) FROM user_shift_schedules
                WHERE schedule_date = ?
                  AND (note IS NULL OR note <> ?)
                """, Integer.class, Date.valueOf(date), DefaultShiftScheduleService.AUTO_NOTE);
        return cnt != null ? cnt : 0;
    }

    private int countMissingActiveUserShifts(LocalDate date) {
        Integer cnt = jdbc.queryForObject("""
                SELECT COUNT(*) FROM users u
                LEFT JOIN employment_profiles ep ON ep.user_id = u.id
                WHERE (u.status IS NULL OR u.status <> 'INACTIVE')
                  AND (ep.start_date IS NULL OR ep.start_date <= ?)
                  AND (ep.end_date IS NULL OR ep.end_date >= ?)
                  AND NOT EXISTS (
                      SELECT 1 FROM user_shift_schedules s
                      WHERE s.user_id = u.id AND s.schedule_date = ?
                  )
                """, Integer.class, Date.valueOf(date), Date.valueOf(date), Date.valueOf(date));
        return cnt != null ? cnt : 0;
    }

    private int countActiveLeaveDays(LocalDate date) {
        if (leaveRequestDayRepository == null) return 0;
        List<LeaveRequestDay> days = leaveRequestDayRepository.findActiveDaysBetween(date, date);
        return days != null ? days.size() : 0;
    }

    /**
     * Non-Destructive: KHÔNG ghi đè {@code payType} gốc của {@code LeaveRequestDay}.
     * Chỉ đánh dấu {@code countsAgainstPeriod = false} và gắn {@code exemptedByExceptionId}
     * (lọc chặt theo phạm vi {@code branchId}/{@code departmentId} nếu có) để có thể hoàn tác nguyên trạng.
     */
    private int exemptLeaveDaysOnDate(LocalDate date, CalendarException sourceException) {
        if (leaveRequestDayRepository == null) return 0;
        List<LeaveRequestDay> overlapping = leaveRequestDayRepository.findActiveDaysBetween(date, date);
        if (overlapping == null || overlapping.isEmpty()) return 0;
        List<LeaveRequestDay> matched = new ArrayList<>();
        for (LeaveRequestDay day : overlapping) {
            if (sourceException != null && !matchesExceptionScope(day, sourceException)) {
                continue;
            }
            day.setCountsAgainstPeriod(false);
            if (sourceException != null && sourceException.getId() != null) {
                day.setExemptedByExceptionId(sourceException.getId());
            }
            matched.add(day);
        }
        if (matched.isEmpty()) return 0;
        leaveRequestDayRepository.saveAll(matched);
        return matched.size();
    }

    private boolean matchesExceptionScope(LeaveRequestDay day, CalendarException exception) {
        if (exception == null) return true;
        if (day == null || day.getLeaveRequest() == null || day.getLeaveRequest().getUser() == null) {
            return exception.getBranchId() == null && exception.getDepartmentId() == null;
        }
        User u = day.getLeaveRequest().getUser();
        Long branchId = u.getBranch() != null ? u.getBranch().getId() : null;
        return exception.matchesScope(branchId, u.getDepartmentId(), null);
    }

    private int restoreExemptedLeaveDays(List<Long> deletedExceptionIds, List<String> warnings) {
        if (leaveRequestDayRepository == null || deletedExceptionIds == null || deletedExceptionIds.isEmpty()) {
            return 0;
        }
        List<LeaveRequestDay> exempted = leaveRequestDayRepository.findByExemptedByExceptionIdIn(deletedExceptionIds);
        if (exempted == null || exempted.isEmpty()) {
            return 0;
        }
        Set<LocalDate> candidateDates = exempted.stream()
                .map(LeaveRequestDay::getLeaveDate)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<LocalDate> lockedSet = new LinkedHashSet<>(findLockedDates(candidateDates));
        List<LeaveRequestDay> toRestore = new ArrayList<>();
        for (LeaveRequestDay day : exempted) {
            if (day.getLeaveDate() != null && lockedSet.contains(day.getLeaveDate())) {
                continue;
            }
            day.setCountsAgainstPeriod(true);
            day.setExemptedByExceptionId(null);
            toRestore.add(day);
        }
        if (!toRestore.isEmpty()) {
            leaveRequestDayRepository.saveAll(toRestore);
            warnings.add("Đã khôi phục nguyên trạng " + toRestore.size() + " ngày nghỉ phép trước đó được miễn trừ.");
        }
        return toRestore.size();
    }

    private Set<LocalDate> intersect(Set<LocalDate> a, Set<LocalDate> b) {
        Set<LocalDate> res = new LinkedHashSet<>(a);
        res.retainAll(b);
        return res;
    }
}
