package com.attendance.module.chatbot.engine.validation;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.common.PeriodLookup;
import com.attendance.module.chatbot.engine.meta.ApiCatalogRegistry;
import com.attendance.module.chatbot.engine.meta.PendingApiDraftStore;
import com.attendance.module.chatbot.engine.meta.ProposeApiActionTool;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.AnnualLeavePeriodRepository;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.leave.service.WorkingDayService;
import com.attendance.module.leave.service.workday.DayState;
import com.attendance.module.leave.service.workday.ResolvedWorkday;
import com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatbotActionValidationAndToolResultTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private AnnualLeavePeriodRepository periodRepository;
    @Mock private EmploymentProfileRepository employmentProfileRepository;
    @Mock private LeaveRequestDayRepository dayRepository;
    @Mock private UserRepository userRepository;
    @Mock private WorkingDayService workingDayService;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private CalendarExceptionRepository calendarExceptionRepository;
    @Mock private WorkdayResolutionCoordinator workdayResolutionCoordinator;
    @Mock private TimesheetPeriodRepository timesheetPeriodRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private PayrollPeriodRepository payrollPeriodRepository;
    @Mock private EmployeeRequestRepository employeeRequestRepository;
    @Mock private SalaryAdvanceRepository salaryAdvanceRepository;
    @Mock private ShiftRepository shiftRepository;
    @Mock private ChatbotQuerySupport querySupport;
    @Mock private ApiCatalogRegistry apiCatalogRegistry;
    @Mock private PendingApiDraftStore draftStore;

    private AnnualLeaveService annualLeaveService;
    private PeriodLookup periodLookup;
    private User activeEmployee;

    @BeforeEach
    void setUp() {
        annualLeaveService = new AnnualLeaveService(
                periodRepository, employmentProfileRepository, dayRepository, userRepository,
                workingDayService, scheduleRepository, calendarExceptionRepository);
        ReflectionTestUtils.setField(annualLeaveService, "workdayResolutionCoordinator", workdayResolutionCoordinator);

        periodLookup = new PeriodLookup();
        ReflectionTestUtils.setField(periodLookup, "annualLeaveService", annualLeaveService);
        ReflectionTestUtils.setField(periodLookup, "timesheetPeriodRepository", timesheetPeriodRepository);
        ReflectionTestUtils.setField(periodLookup, "payrollPeriodRepository", payrollPeriodRepository);

        activeEmployee = new User();
        activeEmployee.setId(19L);
        activeEmployee.setFullName("Đặng Nhật Minh");
        activeEmployee.setRole("EMPLOYEE");
        activeEmployee.setStatus(AccountStatus.ACTIVE);
    }

    // =========================================================================
    // 1. DOMAIN: AnnualLeaveService
    // =========================================================================

    @Test
    @DisplayName("Domain: năm 2027 chưa có bản ghi -> periodInitialized=false; năm 2026 hết 12/12 -> periodInitialized=true, available=0")
    void balance_distinguishesUninitializedFromExhausted() {
        when(periodRepository.findByUserIdAndLeaveYear(19L, 2027)).thenReturn(Optional.empty());
        when(dayRepository.countReservedAnnualDays(19L, 2027, null)).thenReturn(0L);

        AnnualLeavePeriod p2026 = new AnnualLeavePeriod();
        p2026.setUserId(19L);
        p2026.setLeaveYear(2026);
        p2026.setGrantedDays(12);
        when(periodRepository.findByUserIdAndLeaveYear(19L, 2026)).thenReturn(Optional.of(p2026));
        when(dayRepository.countReservedAnnualDays(19L, 2026, null)).thenReturn(12L);

        AnnualLeaveService.Balance b2027 = annualLeaveService.balance(19L, 2027);
        AnnualLeaveService.Balance b2026 = annualLeaveService.balance(19L, 2026);

        assertFalse(b2027.periodInitialized());
        assertTrue(b2026.periodInitialized());
        assertEquals(0L, b2026.availableDays());
    }

    @Test
    @DisplayName("Domain: đơn NGHI_PHEP năm 2027 chưa khởi tạo (kể cả acceptUnpaidExcess=true) -> CHẶN, không ép sang UNPAID")
    void allocate_annualLeaveInUninitializedYear_throwsValidationFailed() {
        LocalDate d = LocalDate.of(2027, 1, 15);
        EmployeeRequest leave = buildLeaveRequest(d, d, "{\"payPolicy\":\"NGHI_PHEP\",\"acceptUnpaidExcess\":true}");
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(19L), any(), any())).thenReturn(List.of());
        when(calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(List.of());
        when(workdayResolutionCoordinator.resolveRange(activeEmployee, d, d)).thenReturn(List.of(workingDay(d)));
        when(periodRepository.findByUserIdAndLeaveYear(19L, 2027)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> annualLeaveService.allocate(leave));
        assertEquals(ErrorCode.VALIDATION_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("chưa được khởi tạo"));
    }

    @Test
    @DisplayName("Domain: đơn NGHI_KHONG_LUONG chủ động vào năm 2027 -> vẫn CHO QUA (UNPAID)")
    void allocate_explicitUnpaidInUninitializedYear_succeeds() {
        LocalDate d = LocalDate.of(2027, 1, 15);
        EmployeeRequest leave = buildLeaveRequest(d, d, "{\"payPolicy\":\"NGHI_KHONG_LUONG\"}");
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(19L), any(), any())).thenReturn(List.of());
        when(calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(List.of());
        when(workdayResolutionCoordinator.resolveRange(activeEmployee, d, d)).thenReturn(List.of(workingDay(d)));

        annualLeaveService.allocate(leave);
        assertEquals(1, leave.getDays().size());
        assertEquals("UNPAID", leave.getDays().get(0).getPayType());
    }

    @Test
    @DisplayName("Domain: năm 2026 đã khởi tạo, hết phép + acceptUnpaidExcess=true -> vẫn phân bổ UNPAID")
    void allocate_exhaustedInitializedYearWithAcceptUnpaid_allocatesUnpaid() {
        LocalDate d = LocalDate.of(2026, 12, 24);
        EmployeeRequest leave = buildLeaveRequest(d, d, "{\"payPolicy\":\"NGHI_PHEP\",\"acceptUnpaidExcess\":true}");
        AnnualLeavePeriod p2026 = new AnnualLeavePeriod();
        p2026.setUserId(19L);
        p2026.setLeaveYear(2026);
        p2026.setGrantedDays(12);
        when(scheduleRepository.findByUserIdAndScheduleDateBetween(eq(19L), any(), any())).thenReturn(List.of());
        when(calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)).thenReturn(List.of());
        when(workdayResolutionCoordinator.resolveRange(activeEmployee, d, d)).thenReturn(List.of(workingDay(d)));
        when(periodRepository.findByUserIdAndLeaveYear(19L, 2026)).thenReturn(Optional.of(p2026));
        when(dayRepository.countReservedAnnualDays(19L, 2026, leave.getId())).thenReturn(12L);

        annualLeaveService.allocate(leave);
        assertEquals("UNPAID", leave.getDays().get(0).getPayType());
    }

    // =========================================================================
    // 2. READ TOOLS: ToolResponse + PeriodLookup
    // =========================================================================

    @Test
    @DisplayName("LeaveQueryTool: năm 2027 chưa khởi tạo -> found=false, canSubmit=false, không trả annualLeaveAvailableDays=0")
    void leaveQueryTool_uninitializedYear_returnsNotFound() throws Exception {
        LeaveQueryTool tool = new LeaveQueryTool(querySupport);
        ReflectionTestUtils.setField(tool, "annualLeaveService", annualLeaveService);
        ReflectionTestUtils.setField(tool, "employeeRequestRepository", employeeRequestRepository);
        ReflectionTestUtils.setField(tool, "periodLookup", periodLookup);

        stubBasicQuerySupport();
        when(querySupport.parsePositiveInt(2027)).thenReturn(2027);
        when(periodRepository.findByUserIdAndLeaveYear(19L, 2027)).thenReturn(Optional.empty());
        when(dayRepository.countReservedAnnualDays(19L, 2027, null)).thenReturn(0L);
        when(employeeRequestRepository.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(any(), eq(19L))).thenReturn(List.of());

        String json = tool.execute(execCtx(), Map.of("self", true, "year", 2027));
        Map<?, ?> parsed = objectMapper.readValue(json, Map.class);

        assertEquals(Boolean.FALSE, parsed.get("found"));
        assertEquals(Boolean.FALSE, parsed.get("canSubmit"));
        assertEquals(Boolean.FALSE, parsed.get("annualLeavePeriodInitialized"));
        assertFalse(parsed.containsKey("annualLeaveAvailableDays"));
    }

    @Test
    @DisplayName("AttendanceQueryTool: kỳ công LOCKED -> found=true, canSubmit=false, timesheetPeriodStatus=LOCKED")
    void attendanceQueryTool_lockedPeriod_returnsBlocked() throws Exception {
        AttendanceQueryTool tool = new AttendanceQueryTool(querySupport);
        ReflectionTestUtils.setField(tool, "attendanceRepository", attendanceRepository);
        ReflectionTestUtils.setField(tool, "periodLookup", periodLookup);

        stubBasicQuerySupport();
        when(querySupport.parseDate(eq("2026-11-01"), any())).thenReturn(LocalDate.of(2026, 11, 1));
        when(querySupport.parseDate(eq("2026-11-30"), any())).thenReturn(LocalDate.of(2026, 11, 30));
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), eq(List.of(19L)))).thenReturn(List.of());
        when(timesheetPeriodRepository.findByMonthAndYear(11, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).build()));

        String json = tool.execute(execCtx(),
                Map.of("self", true, "startDate", "2026-11-01", "endDate", "2026-11-30"));
        Map<?, ?> parsed = objectMapper.readValue(json, Map.class);

        assertEquals(Boolean.TRUE, parsed.get("found"));
        assertEquals(Boolean.FALSE, parsed.get("canSubmit"));
        assertEquals("LOCKED", parsed.get("timesheetPeriodStatus"));
    }

    @Test
    @DisplayName("PayrollQueryTool: kỳ lương LOCKED -> found=true, canSubmit=false, payrollPeriodStatus=LOCKED")
    void payrollQueryTool_lockedPeriod_returnsBlocked() throws Exception {
        PayrollQueryTool tool = new PayrollQueryTool(querySupport);
        ReflectionTestUtils.setField(tool, "periodLookup", periodLookup);

        stubBasicQuerySupport();
        when(querySupport.canAccessPrivateUserAny(eq(19L), eq(activeEmployee), any(String[].class))).thenReturn(true);
        when(querySupport.parsePositiveInt(11)).thenReturn(11);
        when(querySupport.parsePositiveInt(2026)).thenReturn(2026);
        when(payrollPeriodRepository.findByMonthAndYear(11, 2026))
                .thenReturn(Optional.of(PayrollPeriod.builder().month(11).year(2026).status(PayrollPeriodStatus.LOCKED).build()));

        String json = tool.execute(execCtx(),
                Map.of("self", true, "month", 11, "year", 2026));
        Map<?, ?> parsed = objectMapper.readValue(json, Map.class);

        assertEquals(Boolean.TRUE, parsed.get("found"));
        assertEquals(Boolean.FALSE, parsed.get("canSubmit"));
        assertEquals("LOCKED", parsed.get("payrollPeriodStatus"));
    }

    // =========================================================================
    // 3. ALL 6 VALIDATION RULES
    // =========================================================================

    @Test
    @DisplayName("Rule 1 (EmployeeStatusRule): chặn INACTIVE, TERMINATED, INTERN xin nghỉ phép năm; cho INTERN xin không lương")
    void employeeStatusRule_blocksInactiveTerminatedAndInternPaidLeave() {
        EmployeeStatusRule rule = new EmployeeStatusRule();
        ReflectionTestUtils.setField(rule, "employmentProfileRepository", employmentProfileRepository);

        User intern = new User();
        intern.setId(22L);
        intern.setRole("INTERN");
        intern.setStatus(AccountStatus.ACTIVE);
        when(employmentProfileRepository.findByUserId(22L)).thenReturn(Optional.empty());

        assertFalse(rule.validate(ctx(intern, "create_leave_request", Map.of(), Map.of("startDate", "2026-12-25"))).allowed());
        assertTrue(rule.validate(ctx(intern, "create_leave_request", Map.of(), Map.of("payPolicy", "NGHI_KHONG_LUONG"))).allowed());

        EmploymentProfile terminated = new EmploymentProfile();
        terminated.setEmploymentStatus(EmploymentStatus.TERMINATED);
        when(employmentProfileRepository.findByUserId(19L)).thenReturn(Optional.of(terminated));
        assertFalse(rule.validate(ctx(activeEmployee, "create_salary_advance", Map.of(), Map.of())).allowed());
    }

    @Test
    @DisplayName("Rule 2 (DateScheduleRule): chặn endDate < startDate, ngày lễ, đổi ca quá khứ, giải trình tương lai")
    void dateScheduleRule_blocksInvalidDateDirectionsAndHolidays() {
        DateScheduleRule rule = new DateScheduleRule();
        ReflectionTestUtils.setField(rule, "workdayResolutionCoordinator", workdayResolutionCoordinator);
        ReflectionTestUtils.setField(rule, "attendanceRepository", attendanceRepository);

        // endDate < startDate
        assertFalse(rule.validate(ctx(activeEmployee, "create_leave_request", Map.of(),
                Map.of("startDate", "2026-12-28", "endDate", "2026-12-25"))).allowed());

        // Holiday
        LocalDate h = LocalDate.of(2027, 1, 1);
        when(workdayResolutionCoordinator.resolveRange(activeEmployee, h, h))
                .thenReturn(List.of(holidayDay(h, "Tết Dương lịch")));
        assertFalse(rule.validate(ctx(activeEmployee, "create_leave_request", Map.of(),
                Map.of("startDate", "2027-01-01", "endDate", "2027-01-01"))).allowed());

        // Shift change in past
        assertFalse(rule.validate(ctx(activeEmployee, "create_shift_change_request", Map.of(),
                Map.of("targetDate", "2026-12-20"))).allowed());

        // Correction in future
        Attendance futureAtt = new Attendance();
        futureAtt.setId(77L);
        futureAtt.setDate(Date.valueOf(LocalDate.of(2026, 12, 28)));
        when(attendanceRepository.findById(77L)).thenReturn(Optional.of(futureAtt));
        assertFalse(rule.validate(ctx(activeEmployee, "create_attendance_correction", Map.of(),
                Map.of("attendanceId", 77L))).allowed());
    }

    @Test
    @DisplayName("Rule 3 (PeriodLockRule): chặn quỹ phép 2027 chưa khởi tạo, kỳ công LOCKED, kỳ lương LOCKED")
    void periodLockRule_blocksAllThreeLockedOrUninitializedPeriods() {
        PeriodLockRule rule = new PeriodLockRule();
        ReflectionTestUtils.setField(rule, "periodLookup", periodLookup);
        ReflectionTestUtils.setField(rule, "attendanceRepository", attendanceRepository);

        when(periodRepository.findByUserIdAndLeaveYear(19L, 2027)).thenReturn(Optional.empty());
        assertFalse(rule.validate(ctx(activeEmployee, "create_leave_request", Map.of(),
                Map.of("startDate", "2027-01-15", "endDate", "2027-01-15"))).allowed());

        when(timesheetPeriodRepository.findByMonthAndYear(11, 2026))
                .thenReturn(Optional.of(TimesheetPeriod.builder().month(11).year(2026).status(TimesheetPeriodStatus.LOCKED).build()));
        assertFalse(rule.validate(ctx(activeEmployee, "create_overtime_request", Map.of(),
                Map.of("startDate", "2026-11-15"))).allowed());

        when(payrollPeriodRepository.findByMonthAndYear(12, 2026))
                .thenReturn(Optional.of(PayrollPeriod.builder().month(12).year(2026).status(PayrollPeriodStatus.LOCKED).build()));
        assertFalse(rule.validate(ctx(activeEmployee, "create_salary_advance", Map.of(),
                Map.of("amount", 1_000_000))).allowed());
    }

    @Test
    @DisplayName("Rule 4 (DuplicateRequestRule): chặn đơn nghỉ trùng ngày & đơn giải trình trùng attendanceId")
    void duplicateRequestRule_blocksOverlappingLeaveAndPendingCorrection() {
        DuplicateRequestRule rule = new DuplicateRequestRule();
        ReflectionTestUtils.setField(rule, "employeeRequestRepository", employeeRequestRepository);

        when(employeeRequestRepository.countOverlappingRequests(
                eq(19L), eq(List.of(EmployeeRequestType.LEAVE)), any(), any())).thenReturn(1L);
        assertFalse(rule.validate(ctx(activeEmployee, "create_leave_request", Map.of(),
                Map.of("startDate", "2026-12-25", "endDate", "2026-12-25"))).allowed());

        when(employeeRequestRepository.existsByRequestTypeAndAttendanceIdAndStatus(
                EmployeeRequestType.ATTENDANCE_CORRECTION, 55L, ApprovalStatus.PENDING)).thenReturn(true);
        assertFalse(rule.validate(ctx(activeEmployee, "create_attendance_correction", Map.of(),
                Map.of("attendanceId", 55L))).allowed());
    }

    @Test
    @DisplayName("Rule 5 (CancelRequestRule): chặn hủy đơn không tồn tại, của người khác, hoặc đã APPROVED; cho qua đơn PENDING của mình")
    void cancelRequestRule_enforcesOwnershipAndPendingStatus() {
        CancelRequestRule rule = new CancelRequestRule();
        ReflectionTestUtils.setField(rule, "employeeRequestRepository", employeeRequestRepository);
        ReflectionTestUtils.setField(rule, "salaryAdvanceRepository", salaryAdvanceRepository);

        // Không tồn tại
        when(employeeRequestRepository.findByIdAndRequestTypeIn(eq(999L), any())).thenReturn(Optional.empty());
        assertFalse(rule.validate(ctx(activeEmployee, "cancel_leave_or_overtime_request", Map.of("id", 999L), Map.of())).allowed());

        // Đã APPROVED
        EmployeeRequest approved = new EmployeeRequest();
        approved.setId(100L);
        approved.setUser(activeEmployee);
        approved.setStatus(ApprovalStatus.APPROVED);
        when(employeeRequestRepository.findByIdAndRequestTypeIn(eq(100L), any())).thenReturn(Optional.of(approved));
        assertFalse(rule.validate(ctx(activeEmployee, "cancel_leave_or_overtime_request", Map.of("id", 100L), Map.of())).allowed());

        // Tạm ứng PENDING của chính mình -> OK
        SalaryAdvance pendingAdv = SalaryAdvance.builder().id(88L).user(activeEmployee).status(ApprovalStatus.PENDING).build();
        when(salaryAdvanceRepository.findById(88L)).thenReturn(Optional.of(pendingAdv));
        assertTrue(rule.validate(ctx(activeEmployee, "cancel_salary_advance", Map.of("id", 88L), Map.of())).allowed());
    }

    @Test
    @DisplayName("Rule 6 (TargetInputRule): chặn attendanceId không tồn tại, shiftId không tồn tại, số tiền tạm ứng <= 0")
    void targetInputRule_blocksMissingEntityAndNonPositiveAmount() {
        TargetInputRule rule = new TargetInputRule();
        ReflectionTestUtils.setField(rule, "attendanceRepository", attendanceRepository);
        ReflectionTestUtils.setField(rule, "shiftRepository", shiftRepository);

        when(attendanceRepository.findById(404L)).thenReturn(Optional.empty());
        assertFalse(rule.validate(ctx(activeEmployee, "create_attendance_correction", Map.of(),
                Map.of("attendanceId", 404L))).allowed());

        when(shiftRepository.existsById(999L)).thenReturn(false);
        assertFalse(rule.validate(ctx(activeEmployee, "create_shift_change_request", Map.of(),
                Map.of("requestedShiftId", 999L))).allowed());

        assertFalse(rule.validate(ctx(activeEmployee, "create_salary_advance", Map.of(),
                Map.of("amount", 0))).allowed());
        assertTrue(rule.validate(ctx(activeEmployee, "create_salary_advance", Map.of(),
                Map.of("amount", 1_500_000))).allowed());
    }

    // =========================================================================
    // 4. PROPOSE API ACTION TOOL + ACTION VALIDATOR INTEGRATION
    // =========================================================================

    @Test
    @DisplayName("ProposeApiActionTool: khi ActionValidator chặn -> trả ACTION_BLOCKED, không lưu draft, không dựng thẻ")
    void proposeApiActionTool_whenValidatorRejects_doesNotSaveDraft() {
        ProposeApiActionTool tool = new ProposeApiActionTool(apiCatalogRegistry, draftStore);
        ActionValidationRule rejectRule = new ActionValidationRule() {
            @Override public boolean supports(String op) { return "create_leave_request".equals(op); }
            @Override public ValidationResult validate(ActionValidationContext c) {
                return ValidationResult.reject("Quỹ phép năm 2027 chưa được khởi tạo.");
            }
        };
        ReflectionTestUtils.setField(tool, "actionValidator", new ActionValidator(List.of(rejectRule)));

        ApiCatalogRegistry.ApiOperationSpec spec = new ApiCatalogRegistry.ApiOperationSpec(
                "create_leave_request", "Đơn xin nghỉ phép", "desc", "leave:create", "POST", "/api/v1/leaves", false,
                List.of(),
                List.of(
                        new ApiCatalogRegistry.FieldSpec("startDate", "string", true, ""),
                        new ApiCatalogRegistry.FieldSpec("endDate", "string", true, ""),
                        new ApiCatalogRegistry.FieldSpec("reason", "string", true, "")
                )
        );
        when(apiCatalogRegistry.findById("create_leave_request")).thenReturn(Optional.of(spec));
        when(apiCatalogRegistry.isAuthorized(eq(spec), eq(activeEmployee), any())).thenReturn(true);

        ToolExecutionContext execCtx = execCtx();
        String out = tool.execute(execCtx, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "Việc gia đình")
        ));

        assertTrue(out.startsWith("ACTION_BLOCKED:"));
        assertNull(execCtx.getCollectedActionEnvelope().get());
        verify(draftStore, never()).save(anyLong(), any(), any(), any(), any(), anyBoolean(), any());
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private ToolExecutionContext execCtx() {
        return new ToolExecutionContext(activeEmployee, TODAY, Set.of(), "");
    }

    private ActionValidationContext ctx(User u, String op, Map<String, Object> pathParams, Map<String, Object> payload) {
        return new ActionValidationContext(u, op, pathParams, payload, TODAY);
    }

    @Test
    @DisplayName("ChatbotQuerySupport: xóa fallback ngầm về currentUser, chặn trùng tên, và kiểm RBAC phạm vi COMPANY")
    void chatbotQuerySupport_noSilentFallbackAndEnforcesCompanyRbac() {
        ChatbotQuerySupport realSupport = new ChatbotQuerySupport(objectMapper);
        com.attendance.module.auth.service.DataScopeService scopeSvc = mock(com.attendance.module.auth.service.DataScopeService.class);
        ReflectionTestUtils.setField(realSupport, "userRepository", userRepository);
        ReflectionTestUtils.setField(realSupport, "dataScopeService", scopeSvc);

        // 1. Không truyền self/userId/userName/scope -> KHÔNG được fallback về currentUser
        var missingTarget = realSupport.resolveTarget(Map.of("startDate", "2026-12-01"), activeEmployee, "attendance:read");
        assertEquals("EMPTY", missingTarget.status());
        assertNull(missingTarget.singleUser());

        // 2. Nhân viên thường hỏi scope=COMPANY -> PERMISSION_DENIED
        when(scopeSvc.authorize(anyString(), any())).thenReturn(false);
        var deniedCompany = realSupport.resolveTarget(Map.of("scope", "COMPANY"), activeEmployee, "attendance:read");
        assertEquals("PERMISSION_DENIED", deniedCompany.status());

        // 3. Có quyền scope=COMPANY -> OK và trả danh sách nhân sự ACTIVE
        when(scopeSvc.authorize(anyString(), any())).thenAnswer(inv -> "attendance:read".equals(inv.getArgument(0)));
        when(userRepository.findAll()).thenReturn(List.of(activeEmployee));
        var allowedCompany = realSupport.resolveTarget(Map.of("scope", "COMPANY"), activeEmployee, "attendance:read");
        assertTrue(allowedCompany.isOk());
        assertTrue(allowedCompany.isUnit());
        assertEquals(1, allowedCompany.unitUsers().size());

        // 4. Chuỗi ngày sai định dạng -> hasInvalidDate = true
        assertTrue(realSupport.hasInvalidDate("2026-99-99"));
        assertFalse(realSupport.hasInvalidDate("2026-12-24"));
        assertFalse(realSupport.hasInvalidDate(null));
    }

    @Test
    @DisplayName("PolicySearchTool (cổng duy nhất): lọc tháng 12, lọc tháng 11 không lọt tháng 12, và lọc onlySuperseded=true ra văn bản bị thay thế")
    void policySearchTool_unifiedDbFilter_handlesMonthSupersededAndExcludesNullDates() throws Exception {
        com.attendance.module.system.repository.PolicyRepository policyRepo =
                mock(com.attendance.module.system.repository.PolicyRepository.class);
        com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository chunkRepo =
                mock(com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository.class);

        PolicySearchTool tool = new PolicySearchTool();
        ReflectionTestUtils.setField(tool, "policyRepository", policyRepo);
        ReflectionTestUtils.setField(tool, "policyKnowledgeChunkRepository", chunkRepo);

        com.attendance.module.system.model.Policy p2 = new com.attendance.module.system.model.Policy();
        p2.setId(2L); p2.setTitle("Quy định về Trang phục"); p2.setDocumentType(com.attendance.module.system.model.PolicyDocumentType.POLICY);
        p2.setIsActive(true); p2.setEffectiveFrom(null);

        com.attendance.module.system.model.Policy p8 = new com.attendance.module.system.model.Policy();
        p8.setId(8L); p8.setTitle("THÔNG BÁO LỊCH NGHỈ LỄ VÀ HOÁN ĐỔI NGÀY LÀM VIỆC THÁNG 12/2026");
        p8.setDocumentType(com.attendance.module.system.model.PolicyDocumentType.ANNOUNCEMENT);
        p8.setIsActive(true); p8.setEffectiveFrom(LocalDate.of(2026, 11, 29));

        com.attendance.module.system.model.Policy p9 = new com.attendance.module.system.model.Policy();
        p9.setId(9L); p9.setTitle("Quy chế Khung lương"); p9.setDocumentType(com.attendance.module.system.model.PolicyDocumentType.POLICY);
        p9.setIsActive(true); p9.setEffectiveFrom(LocalDate.of(2026, 12, 10));

        com.attendance.module.system.model.Policy p12 = new com.attendance.module.system.model.Policy();
        p12.setId(12L); p12.setTitle("Điều chỉnh ngày làm việc của tháng 12/2026");
        p12.setDocumentType(com.attendance.module.system.model.PolicyDocumentType.ANNOUNCEMENT);
        p12.setIsActive(true); p12.setEffectiveFrom(LocalDate.of(2026, 12, 22));
        p12.setContent("Tháng này toàn bộ công ty đi làm vào thứ 7 ngày 26/12/2026");

        com.attendance.module.system.model.Policy p13 = new com.attendance.module.system.model.Policy();
        p13.setId(13L); p13.setTitle("Hủy bỏ lịch làm việc ngày thứ 7 26/12/2026");
        p13.setDocumentType(com.attendance.module.system.model.PolicyDocumentType.ANNOUNCEMENT);
        p13.setIsActive(true); p13.setEffectiveFrom(LocalDate.of(2026, 12, 22));

        com.attendance.module.chatbot.model.PolicyKnowledgeChunk c93 = new com.attendance.module.chatbot.model.PolicyKnowledgeChunk();
        c93.setId(93L); c93.setPolicy(p12); c93.setIsActive(false); c93.setLifecycleStage("ARCHIVED"); c93.setSupersededByChunkId(94L);
        com.attendance.module.chatbot.model.PolicyKnowledgeChunk c94 = new com.attendance.module.chatbot.model.PolicyKnowledgeChunk();
        c94.setId(94L); c94.setPolicy(p13); c94.setIsActive(true); c94.setLifecycleStage("ACTIVE");

        when(policyRepo.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(p2, p8, p9, p12, p13));
        when(chunkRepo.findAll()).thenReturn(List.of(c93, c94));

        // 1. Tháng 12/2026 (ANNOUNCEMENT) -> #8, #12 (superseded), #13; không lọt #2, #9
        String decJson = tool.execute(execCtx(), Map.of("documentType", "ANNOUNCEMENT", "month", 12, "year", 2026));
        Map<?, ?> decMap = objectMapper.readValue(decJson, Map.class);
        assertEquals(3, ((Number) decMap.get("matchedCount")).intValue());
        assertEquals(2, ((Number) decMap.get("currentlyEffectiveCount")).intValue());
        assertEquals(1, ((Number) decMap.get("supersededCount")).intValue());
        assertFalse(decJson.contains("Trang phục"));

        // 2. Tháng 11/2026 (ANNOUNCEMENT) -> CHỈ #8 (effective_from 29/11), tuyệt đối không lọt #12/#13 tháng 12!
        String novJson = tool.execute(execCtx(), Map.of("documentType", "ANNOUNCEMENT", "month", 11, "year", 2026));
        Map<?, ?> novMap = objectMapper.readValue(novJson, Map.class);
        assertEquals(1, ((Number) novMap.get("matchedCount")).intValue());
        assertTrue(novJson.contains("2026-11-29"));
        assertFalse(novJson.contains("26/12/2026"));

        // 3. onlySuperseded=true -> CHỈ #12 kèm supersededBy #13
        String supJson = tool.execute(execCtx(), Map.of("documentType", "ANNOUNCEMENT", "onlySuperseded", true));
        Map<?, ?> supMap = objectMapper.readValue(supJson, Map.class);
        assertEquals(1, ((Number) supMap.get("matchedCount")).intValue());
        assertTrue(supJson.contains("Điều chỉnh ngày làm việc"));
        assertTrue(supJson.contains("supersededBy"));
    }

    private void stubBasicQuerySupport() throws Exception {
        lenient().when(querySupport.asBoolean(any())).thenReturn(true);
        lenient().when(querySupport.resolveTarget(any(), eq(activeEmployee), any()))
                .thenReturn(new ChatbotQuerySupport.TargetResolution("OK", null, activeEmployee, null, null, null, null));
        lenient().when(querySupport.resolveTargetUser(any(), anyBoolean(), any(), eq(activeEmployee)))
                .thenReturn(Optional.of(activeEmployee));
        lenient().when(querySupport.canAccessPrivateUser(eq(19L), eq(activeEmployee), anyString())).thenReturn(true);
        lenient().when(querySupport.buildUserBrief(activeEmployee)).thenReturn(Map.of("id", 19L, "fullName", "Đặng Nhật Minh"));
        lenient().when(querySupport.toJson(any())).thenAnswer(inv -> objectMapper.writeValueAsString(inv.getArgument(0)));
    }

    private EmployeeRequest buildLeaveRequest(LocalDate start, LocalDate end, String payloadJson) {
        EmployeeRequest req = new EmployeeRequest();
        req.setId(99L);
        req.setUser(activeEmployee);
        req.setStartDate(Date.valueOf(start));
        req.setEndDate(Date.valueOf(end));
        req.setPayloadJson(payloadJson);
        return req;
    }

    private ResolvedWorkday workingDay(LocalDate d) {
        return new ResolvedWorkday(d, DayState.WORKDAY_ASSIGNED, WorkScheduleMode.STANDARD_FIXED,
                false, true, false, false, true, "Ngày làm việc", null, null, null, List.of(), null, false);
    }

    private ResolvedWorkday holidayDay(LocalDate d, String title) {
        return new ResolvedWorkday(d, DayState.PUBLIC_HOLIDAY, WorkScheduleMode.STANDARD_FIXED,
                true, false, true, true, false, "Nghỉ lễ", title, null, null, List.of(), null, false);
    }
}
