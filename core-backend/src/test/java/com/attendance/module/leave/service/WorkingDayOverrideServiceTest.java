package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.service.WorkingDayOverrideService.ComposableRuleCommand;
import com.attendance.module.leave.service.WorkingDayOverrideService.WorkingDayOverrideResponse;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.system.service.AnnouncementScheduleSyncService;
import com.attendance.security.ResourceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử toàn diện CRUD API {@link WorkingDayOverrideService} cho 13 trường quy tắc tổ hợp V121:
 * validation, chặn kỳ công LOCKED, không ghi đè quy tắc toàn công ty khi tạo quy tắc chi nhánh,
 * và phân quyền phạm vi chi nhánh (HR Đà Nẵng vs HR Tổng).
 */
@ExtendWith(MockitoExtension.class)
class WorkingDayOverrideServiceTest {

    @Mock private CalendarExceptionRepository calendarRepo;
    @Mock private AnnouncementScheduleSyncService syncService;
    @Mock private DataScopeService dataScopeService;
    @Mock private BranchRepository branchRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private ShiftRepository shiftRepository;

    private JdbcTemplate jdbc;
    private WorkingDayOverrideService service;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:wdo_test_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        ds.setUsername("sa");
        ds.setPassword("");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE timesheet_periods (id BIGINT AUTO_INCREMENT PRIMARY KEY, `year` INT, `month` INT, status VARCHAR(30))");

        service = new WorkingDayOverrideService(calendarRepo);
        ReflectionTestUtils.setField(service, "announcementScheduleSyncService", syncService);
        ReflectionTestUtils.setField(service, "jdbcTemplate", jdbc);
        ReflectionTestUtils.setField(service, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(service, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(service, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(service, "shiftRepository", shiftRepository);

        lenient().when(dataScopeService.authorize(any(), any())).thenReturn(true);
        lenient().when(calendarRepo.save(any(CalendarException.class))).thenAnswer(inv -> {
            CalendarException e = inv.getArgument(0);
            if (e.getId() == null) e.setId(100L);
            return e;
        });
    }

    @Test
    @DisplayName("1. Tạo ngoại lệ đủ 13 trường V121 (Đà Nẵng về sớm 15:00 miễn phạt trễ & miễn GPS) + đồng bộ sync")
    void upsertRule_persistsAll13FieldsAndReconciles() {
        LocalDate d = LocalDate.of(2026, 7, 10);
        Branch danang = Branch.builder().id(2L).branchName("Đà Nẵng").build();
        Department eng = Department.builder().id(10L).departmentName("Kỹ thuật").branch(danang).build();

        when(branchRepository.existsById(2L)).thenReturn(true);
        when(departmentRepository.findById(10L)).thenReturn(Optional.of(eng));
        when(shiftRepository.existsById(1L)).thenReturn(true);
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, d)).thenReturn(List.of());

        ComposableRuleCommand cmd = new ComposableRuleCommand(
                null, d, d, true, "Về sớm 15:00 mưa bão",
                2L, 10L, 1L,
                LocalTime.of(9, 0), LocalTime.of(15, 0),
                true, new BigDecimal("1.00"), false, "WORKDAY",
                true, true, true
        );

        WorkingDayOverrideResponse res = service.upsertRule(cmd);

        assertThat(res.id()).isEqualTo(100L);
        assertThat(res.branchId()).isEqualTo(2L);
        assertThat(res.departmentId()).isEqualTo(10L);
        assertThat(res.shiftId()).isEqualTo(1L);
        assertThat(res.overrideStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(res.overrideEndTime()).isEqualTo(LocalTime.of(15, 0));
        assertThat(res.countsInNominalWorkdays()).isTrue();
        assertThat(res.excusePayRate()).isEqualByComparingTo("1.00");
        assertThat(res.otDayType()).isEqualTo("WORKDAY");
        assertThat(res.waiveLate()).isTrue();
        assertThat(res.waiveEarlyLeave()).isTrue();
        assertThat(res.allowRemoteWithoutGps()).isTrue();
        verify(syncService).reconcileSingleException(any(CalendarException.class), eq(null));
    }

    @Test
    @DisplayName("2. Validation chặt: chặn overrideStart >= overrideEnd, excusePayRate ngoài [0..1], otDayType sai, phòng ban lệch chi nhánh")
    void upsertRule_validatesInvalidInputs() {
        LocalDate d = LocalDate.of(2026, 7, 10);

        // overrideStart >= overrideEnd
        assertThatThrownBy(() -> service.upsertRule(new ComposableRuleCommand(
                null, d, d, true, "Sai giờ", null, null, null,
                LocalTime.of(15, 0), LocalTime.of(9, 0),
                true, BigDecimal.ONE, false, "WORKDAY", false, false, false)))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.VALIDATION_FAILED);

        // excusePayRate = 1.50 (> 1.00)
        assertThatThrownBy(() -> service.upsertRule(new ComposableRuleCommand(
                null, d, d, false, "Sai tỷ lệ", null, null, null,
                null, null, true, new BigDecimal("1.50"), true, "REST_DAY", false, false, false)))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.VALIDATION_FAILED);

        // otDayType không hợp lệ
        assertThatThrownBy(() -> service.upsertRule(new ComposableRuleCommand(
                null, d, d, true, "Sai OT", null, null, null,
                null, null, true, BigDecimal.ONE, false, "SUPER_DAY", false, false, false)))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.VALIDATION_FAILED);

        // Phòng ban thuộc chi nhánh 1 nhưng truyền branchId = 2
        Branch hanoi = Branch.builder().id(1L).branchName("Hà Nội").build();
        Department hanoiDept = Department.builder().id(11L).departmentName("Kỹ thuật HN").branch(hanoi).build();
        when(branchRepository.existsById(2L)).thenReturn(true);
        when(departmentRepository.findById(11L)).thenReturn(Optional.of(hanoiDept));

        assertThatThrownBy(() -> service.upsertRule(new ComposableRuleCommand(
                null, d, d, true, "Lệch chi nhánh", 2L, 11L, null,
                null, null, true, BigDecimal.ONE, false, "WORKDAY", false, false, false)))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Phòng ban không thuộc chi nhánh");
    }

    @Test
    @DisplayName("3. Chặn tạo/sửa/xóa ngoại lệ thuộc kỳ công đã LOCKED")
    void upsertAndDelete_blockedWhenTimesheetPeriodIsLocked() {
        LocalDate lockedDay = LocalDate.of(2026, 6, 15);
        jdbc.update("INSERT INTO timesheet_periods (`year`, `month`, status) VALUES (2026, 6, 'LOCKED')");

        assertThatThrownBy(() -> service.upsertRule(new ComposableRuleCommand(
                null, lockedDay, lockedDay, true, "Thử sửa kỳ đã khóa",
                null, null, null, null, null, true, BigDecimal.ONE, false, "WORKDAY", false, false, false)))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("kỳ công đã khóa");

        CalendarException lockedEntity = CalendarException.builder()
                .id(55L).dayType(CalendarExceptionDayType.COMPENSATORY_OFF)
                .startDate(lockedDay).endDate(lockedDay).status(AccountStatus.ACTIVE).build();
        when(calendarRepo.findById(55L)).thenReturn(Optional.of(lockedEntity));

        assertThatThrownBy(() -> service.deleteById(55L))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("kỳ công đã khóa");
        verify(calendarRepo, never()).delete(any());
    }

    @Test
    @DisplayName("4. Không ghi đè quy tắc toàn công ty khi tạo quy tắc riêng cho chi nhánh Đà Nẵng cùng ngày")
    void upsertRule_branchRuleDoesNotOverwriteCompanyWideRule() {
        LocalDate d = LocalDate.of(2026, 7, 15);
        CalendarException companyRule = CalendarException.builder()
                .id(10L).title("Toàn công ty về sớm 16:00")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY)
                .startDate(d).endDate(d).branchId(null).isWorkingDay(true).status(AccountStatus.ACTIVE).build();

        when(branchRepository.existsById(2L)).thenReturn(true);
        when(calendarRepo.findActiveOverridesOnDate(WorkingDayOverrideService.OVERRIDE_TYPES, d))
                .thenReturn(List.of(companyRule));

        service.upsertRule(new ComposableRuleCommand(
                null, d, d, false, "Đà Nẵng ngừng việc bão 70%",
                2L, null, null, null, null,
                true, new BigDecimal("0.70"), true, "REST_DAY", false, false, false));

        ArgumentCaptor<CalendarException> savedCaptor = ArgumentCaptor.forClass(CalendarException.class);
        verify(calendarRepo).save(savedCaptor.capture());

        // Tạo bản ghi MỚI (id != 10L), không đè lên companyRule!
        assertThat(savedCaptor.getValue()).isNotSameAs(companyRule);
        assertThat(savedCaptor.getValue().getBranchId()).isEqualTo(2L);
        assertThat(companyRule.getBranchId()).isNull();
        assertThat(companyRule.getTitle()).isEqualTo("Toàn công ty về sớm 16:00");
    }

    @Test
    @DisplayName("5. Phân quyền phạm vi: HR Đà Nẵng bị chặn 403 khi tạo quy tắc toàn công ty hoặc Hà Nội; listAll ẩn quy tắc Hà Nội")
    void scopeAuthorization_enforcesBranchBoundaries() {
        LocalDate d = LocalDate.of(2026, 7, 20);
        // Giả lập HR chi nhánh Đà Nẵng (chỉ được phép trên branchId = 2L)
        when(dataScopeService.authorize(any(), any(ResourceContext.class))).thenAnswer(inv -> {
            ResourceContext ctx = inv.getArgument(1);
            return Long.valueOf(2L).equals(ctx.getBranchId());
        });

        // Tạo quy tắc toàn công ty (branchId = null) -> bị chặn AccessDeniedException
        assertThatThrownBy(() -> service.upsertRule(new ComposableRuleCommand(
                null, d, d, true, "Thử tạo toàn công ty",
                null, null, null, null, null, true, BigDecimal.ONE, false, "WORKDAY", false, false, false)))
                .isInstanceOf(AccessDeniedException.class);

        // Tạo quy tắc Hà Nội (branchId = 1L) -> bị chặn AccessDeniedException
        when(branchRepository.existsById(1L)).thenReturn(true);
        assertThatThrownBy(() -> service.upsertRule(new ComposableRuleCommand(
                null, d, d, true, "Thử tạo Hà Nội",
                1L, null, null, null, null, true, BigDecimal.ONE, false, "WORKDAY", false, false, false)))
                .isInstanceOf(AccessDeniedException.class);

        // listAll(): HR Đà Nẵng thấy quy tắc toàn công ty + Đà Nẵng, KHÔNG thấy quy tắc Hà Nội
        CalendarException companyEx = CalendarException.builder().id(1L).title("Toàn công ty")
                .dayType(CalendarExceptionDayType.COMPENSATORY_WORKDAY).startDate(d).endDate(d).build();
        CalendarException danangEx = CalendarException.builder().id(2L).title("Đà Nẵng").branchId(2L)
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF).startDate(d).endDate(d).build();
        CalendarException hanoiEx = CalendarException.builder().id(3L).title("Hà Nội").branchId(1L)
                .dayType(CalendarExceptionDayType.COMPENSATORY_OFF).startDate(d).endDate(d).build();
        when(calendarRepo.findByDayTypeInOrderByStartDateAsc(WorkingDayOverrideService.OVERRIDE_TYPES))
                .thenReturn(List.of(companyEx, danangEx, hanoiEx));

        List<WorkingDayOverrideResponse> visible = service.listAll();
        assertThat(visible).extracting(WorkingDayOverrideResponse::id).containsExactly(1L, 2L);
    }
}
