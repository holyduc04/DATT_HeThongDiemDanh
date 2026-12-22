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
import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.model.PolicyVisibility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AnnouncementScheduleSyncServiceTest {

    private JdbcTemplate jdbc;
    private CalendarExceptionRepository calendarRepo;
    private PublicHolidayService publicHolidayService;
    private WorkingDayOverrideService overrideService;
    private LeaveRequestDayRepository leaveDayRepo;
    private DefaultShiftScheduleService defaultShiftService;
    private WorkingDayService workingDayService;
    private AnnouncementScheduleSyncService syncService;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:ann_sync_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        jdbc = new JdbcTemplate(ds);

        jdbc.execute("CREATE TABLE timesheet_periods (id BIGINT AUTO_INCREMENT PRIMARY KEY, `year` INT, `month` INT, status VARCHAR(30))");
        jdbc.execute("CREATE TABLE users (id BIGINT PRIMARY KEY, status VARCHAR(30))");
        jdbc.execute("CREATE TABLE employment_profiles (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, start_date DATE, end_date DATE)");
        jdbc.execute("CREATE TABLE user_shift_schedules (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, schedule_date DATE, note VARCHAR(255))");
        jdbc.execute("CREATE TABLE attendances (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT, work_date DATE)");

        calendarRepo = mock(CalendarExceptionRepository.class);
        publicHolidayService = mock(PublicHolidayService.class);
        overrideService = mock(WorkingDayOverrideService.class);
        leaveDayRepo = mock(LeaveRequestDayRepository.class);
        defaultShiftService = mock(DefaultShiftScheduleService.class);
        workingDayService = mock(WorkingDayService.class);

        syncService = new AnnouncementScheduleSyncService(calendarRepo, jdbc);
        ReflectionTestUtils.setField(syncService, "publicHolidayService", publicHolidayService);
        ReflectionTestUtils.setField(syncService, "workingDayOverrideService", overrideService);
        ReflectionTestUtils.setField(syncService, "leaveRequestDayRepository", leaveDayRepo);
        ReflectionTestUtils.setField(syncService, "defaultShiftScheduleService", defaultShiftService);
        ReflectionTestUtils.setField(syncService, "workingDayService", workingDayService);
    }

    @Test
    void previewCountsAutoShiftsToRemoveManualConflictsAndLockedPeriods() {
        LocalDate holDate = LocalDate.of(2027, 1, 1);
        LocalDate lockedDate = LocalDate.of(2026, 11, 10);
        jdbc.update("INSERT INTO timesheet_periods (`year`, `month`, status) VALUES (2026, 11, 'LOCKED')");
        jdbc.update("INSERT INTO user_shift_schedules (user_id, schedule_date, note) VALUES (1, '2027-01-01', ?)",
                DefaultShiftScheduleService.AUTO_NOTE);
        jdbc.update("INSERT INTO user_shift_schedules (user_id, schedule_date, note) VALUES (2, '2027-01-01', ?)",
                DefaultShiftScheduleService.AUTO_NOTE);
        // User 2 already has attendance -> must NOT be counted as removable
        jdbc.update("INSERT INTO attendances (user_id, work_date) VALUES (2, '2027-01-01')");
        // User 3 has manual shift -> counted as manual conflict
        jdbc.update("INSERT INTO user_shift_schedules (user_id, schedule_date, note) VALUES (3, '2027-01-01', 'Trực lễ Tết')");

        PolicyDTO.HolidayItem h1 = new PolicyDTO.HolidayItem();
        h1.setHolidayName("Tết Dương lịch");
        h1.setStartDate(holDate);
        h1.setEndDate(holDate);

        PolicyDTO.HolidayItem hLocked = new PolicyDTO.HolidayItem();
        hLocked.setHolidayName("Ngày đã khóa");
        hLocked.setStartDate(lockedDate);
        hLocked.setEndDate(lockedDate);

        PolicyDTO.ScheduleSyncPreviewRequest req = new PolicyDTO.ScheduleSyncPreviewRequest();
        req.setVisibility(PolicyVisibility.PUBLIC);
        req.setSyncHolidays(true);
        req.setHolidays(List.of(h1, hLocked));

        var summary = syncService.preview(req);
        assertTrue(summary.isEligibleForCompanySync());
        assertEquals(2, summary.getHolidayDaysCount());
        assertEquals(1, summary.getAutoShiftsRemoved());
        assertEquals(1, summary.getManualShiftConflicts());
        assertEquals(List.of(lockedDate), summary.getLockedPeriodDates());
        assertTrue(summary.getWarnings().stream().anyMatch(w -> w.contains("kỳ công đã khóa")));
        assertTrue(summary.getWarnings().stream().anyMatch(w -> w.contains("ca phân công thủ công")));
    }

    @Test
    void syncReviewedAnnouncementDeletesAutoShiftsWithoutAttendancePreservesManualAndCreatesSundayMakeup() {
        LocalDate holDate = LocalDate.of(2027, 1, 1);
        LocalDate compOffDate = LocalDate.of(2027, 1, 8);
        LocalDate sundayMakeup = LocalDate.of(2027, 1, 10);

        jdbc.update("INSERT INTO user_shift_schedules (user_id, schedule_date, note) VALUES (1, '2027-01-01', ?)",
                DefaultShiftScheduleService.AUTO_NOTE);
        jdbc.update("INSERT INTO user_shift_schedules (user_id, schedule_date, note) VALUES (2, '2027-01-01', 'Trực bảo vệ')");
        jdbc.update("INSERT INTO user_shift_schedules (user_id, schedule_date, note) VALUES (1, '2027-01-08', ?)",
                DefaultShiftScheduleService.AUTO_NOTE);

        LeaveRequestDay swapLeave = new LeaveRequestDay();
        swapLeave.setCountsAgainstPeriod(true);
        swapLeave.setPayType("PAID_ANNUAL");
        when(leaveDayRepo.findActiveDaysBetween(compOffDate, compOffDate)).thenReturn(List.of(swapLeave));
        when(defaultShiftService.assignDefaultShiftForActiveUsersOnDate(sundayMakeup, 9L)).thenReturn(5);

        Policy saved = Policy.builder()
                .id(10L).title("Lịch nghỉ Tết").documentType(PolicyDocumentType.ANNOUNCEMENT)
                .visibility(PolicyVisibility.PUBLIC).isActive(true).build();
        PolicyDTO.Request req = new PolicyDTO.Request();
        req.setSyncHolidays(true);
        PolicyDTO.HolidayItem h = new PolicyDTO.HolidayItem();
        h.setHolidayName("Tết Dương lịch");
        h.setStartDate(holDate);
        h.setEndDate(holDate);
        h.setPayMultiplier(new BigDecimal("3.00"));
        req.setHolidays(List.of(h));

        req.setSyncWorkingDayOverrides(true);
        PolicyDTO.WorkingDayOverrideItem off = new PolicyDTO.WorkingDayOverrideItem();
        off.setWorkDate(compOffDate);
        off.setIsWorkingDay(false);
        off.setReason("Nghỉ hoán đổi");
        PolicyDTO.WorkingDayOverrideItem makeup = new PolicyDTO.WorkingDayOverrideItem();
        makeup.setWorkDate(sundayMakeup);
        makeup.setIsWorkingDay(true);
        makeup.setReason("Đi làm bù Chủ Nhật");
        req.setWorkingDayOverrides(List.of(off, makeup));

        var summary = syncService.syncReviewedAnnouncement(saved, req, User.builder().id(9L).build());

        // Non-Destructive Overlay: không xóa ca nền tự sinh, chỉ miễn trừ phép & bù ca làm bù Chủ Nhật
        assertEquals(0, summary.getAutoShiftsRemoved());
        assertEquals(1, summary.getManualShiftConflicts());
        assertEquals(5, summary.getAutoShiftsCreated());
        assertEquals(1, summary.getLeaveDaysExempted());
        assertFalse(swapLeave.getCountsAgainstPeriod());
        // payType gốc phải được giữ nguyên tuyệt đối (không ghi đè thành SWAP_OFF_EXEMPT)
        assertEquals("PAID_ANNUAL", swapLeave.getPayType());

        // Cả ca nền tự sinh lẫn ca thủ công trên 2027-01-01 đều được giữ nguyên trong DB (overlay lúc đọc)
        Integer remainingShifts = jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_shift_schedules WHERE schedule_date = '2027-01-01'",
                Integer.class);
        assertEquals(2, remainingShifts);
    }

    @Test
    void syncRejectsSameDayBeingBothHolidayAndCompensatoryWorkday() {
        LocalDate conflictDate = LocalDate.of(2027, 1, 1);
        Policy saved = Policy.builder()
                .id(11L).visibility(PolicyVisibility.PUBLIC).isActive(true).build();
        PolicyDTO.Request req = new PolicyDTO.Request();
        req.setSyncHolidays(true);
        PolicyDTO.HolidayItem h = new PolicyDTO.HolidayItem();
        h.setHolidayName("Lễ");
        h.setStartDate(conflictDate);
        h.setEndDate(conflictDate);
        req.setHolidays(List.of(h));

        req.setSyncWorkingDayOverrides(true);
        PolicyDTO.WorkingDayOverrideItem makeup = new PolicyDTO.WorkingDayOverrideItem();
        makeup.setWorkDate(conflictDate);
        makeup.setIsWorkingDay(true);
        req.setWorkingDayOverrides(List.of(makeup));

        AppException ex = assertThrows(AppException.class,
                () -> syncService.syncReviewedAnnouncement(saved, req, User.builder().id(1L).build()));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
    }

    @Test
    void privateAnnouncementNeverSyncsCompanyCalendar() {
        Policy saved = Policy.builder()
                .id(12L).visibility(PolicyVisibility.PRIVATE).isActive(true).build();
        PolicyDTO.Request req = new PolicyDTO.Request();
        req.setSyncHolidays(true);
        PolicyDTO.HolidayItem h = new PolicyDTO.HolidayItem();
        h.setHolidayName("Lễ nội bộ");
        h.setStartDate(LocalDate.of(2027, 1, 1));
        h.setEndDate(LocalDate.of(2027, 1, 1));
        req.setHolidays(List.of(h));

        var summary = syncService.syncReviewedAnnouncement(saved, req, User.builder().id(1L).build());
        assertFalse(summary.isEligibleForCompanySync());
        verifyNoInteractions(publicHolidayService);
        verifyNoInteractions(overrideService);
    }

    @Test
    void deactivateRollsBackOnlyFutureUnlockedExceptions() {
        LocalDate past = LocalDate.now().minusDays(5);
        LocalDate future = LocalDate.now().plusDays(15);
        CalendarException pastEx = CalendarException.builder()
                .id(1L).title("Lễ cũ").dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(past).endDate(past).status(AccountStatus.ACTIVE).sourcePolicyId(50L).build();
        CalendarException futureEx = CalendarException.builder()
                .id(2L).title("Lễ tương lai").dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(future).endDate(future).status(AccountStatus.ACTIVE).sourcePolicyId(50L).build();

        LeaveRequestDay exemptedDay = new LeaveRequestDay();
        exemptedDay.setLeaveDate(future);
        exemptedDay.setPayType("PAID_ANNUAL");
        exemptedDay.setCountsAgainstPeriod(false);
        exemptedDay.setExemptedByExceptionId(futureEx.getId());

        when(calendarRepo.findBySourcePolicyId(50L)).thenReturn(List.of(pastEx, futureEx));
        when(leaveDayRepo.findByExemptedByExceptionIdIn(List.of(futureEx.getId()))).thenReturn(List.of(exemptedDay));
        when(workingDayService.isWorkingDay(future)).thenReturn(true);
        when(workingDayService.findActiveHoliday(future)).thenReturn(java.util.Optional.empty());
        when(defaultShiftService.assignDefaultShiftForActiveUsersOnDate(future, 1L)).thenReturn(3);

        Policy policy = Policy.builder().id(50L).documentType(PolicyDocumentType.ANNOUNCEMENT).build();
        var summary = syncService.rollbackFutureUnlockedOnDeactivate(policy, User.builder().id(1L).build());

        verify(calendarRepo).deleteAll(List.of(futureEx));
        assertTrue(exemptedDay.getCountsAgainstPeriod());
        assertNull(exemptedDay.getExemptedByExceptionId());
        assertEquals("PAID_ANNUAL", exemptedDay.getPayType());
        assertEquals(3, summary.getAutoShiftsCreated());
        assertTrue(summary.getWarnings().stream().anyMatch(w -> w.contains("Giữ nguyên lịch sử")));
        assertTrue(summary.getWarnings().stream().anyMatch(w -> w.contains("khôi phục nguyên trạng 1 ngày nghỉ phép")));
    }

    @Test
    void deactivateNeverDeletesOrRestoresLeaveInsideLockedPeriod() {
        LocalDate lockedFuture = LocalDate.now().plusMonths(1).withDayOfMonth(10);
        jdbc.update("INSERT INTO timesheet_periods (`year`, `month`, status) VALUES (?, ?, 'LOCKED')",
                lockedFuture.getYear(), lockedFuture.getMonthValue());

        CalendarException lockedEx = CalendarException.builder()
                .id(99L).title("Lễ thuộc kỳ đã khóa").dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(lockedFuture).endDate(lockedFuture).status(AccountStatus.ACTIVE).sourcePolicyId(60L).build();
        LeaveRequestDay lockedLeave = new LeaveRequestDay();
        lockedLeave.setLeaveDate(lockedFuture);
        lockedLeave.setPayType("PAID_ANNUAL");
        lockedLeave.setCountsAgainstPeriod(false);
        lockedLeave.setExemptedByExceptionId(99L);

        when(calendarRepo.findBySourcePolicyId(60L)).thenReturn(List.of(lockedEx));

        Policy policy = Policy.builder().id(60L).documentType(PolicyDocumentType.ANNOUNCEMENT).build();
        var summary = syncService.rollbackFutureUnlockedOnDeactivate(policy, User.builder().id(1L).build());

        verify(calendarRepo, never()).deleteAll(any());
        assertFalse(lockedLeave.getCountsAgainstPeriod());
        assertEquals(99L, lockedLeave.getExemptedByExceptionId());
        assertTrue(summary.getWarnings().stream().anyMatch(w -> w.contains("kỳ công đã khóa")));
    }

    @Test
    void previewWarnsAndSyncBlocksWhenOverrideMissingWorkDate() {
        PolicyDTO.WorkingDayOverrideItem missingDate = new PolicyDTO.WorkingDayOverrideItem();
        missingDate.setBranchId(2L);
        missingDate.setIsWorkingDay(true);
        missingDate.setAllowRemoteWithoutGps(true);
        missingDate.setReason("Remote mưa bão miền Trung");

        PolicyDTO.ScheduleSyncPreviewRequest previewReq = new PolicyDTO.ScheduleSyncPreviewRequest();
        previewReq.setVisibility(PolicyVisibility.PUBLIC);
        previewReq.setSyncWorkingDayOverrides(true);
        previewReq.setWorkingDayOverrides(List.of(missingDate));

        var preview = syncService.preview(previewReq);
        assertTrue(preview.getWarnings().stream().anyMatch(w -> w.contains("chưa điền ngày áp dụng")));

        Policy saved = Policy.builder().id(70L).visibility(PolicyVisibility.PUBLIC).isActive(true).build();
        PolicyDTO.Request saveReq = new PolicyDTO.Request();
        saveReq.setSyncWorkingDayOverrides(true);
        saveReq.setWorkingDayOverrides(List.of(missingDate));

        AppException ex = assertThrows(AppException.class,
                () -> syncService.syncReviewedAnnouncement(saved, saveReq, User.builder().id(1L).build()));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
    }
}
