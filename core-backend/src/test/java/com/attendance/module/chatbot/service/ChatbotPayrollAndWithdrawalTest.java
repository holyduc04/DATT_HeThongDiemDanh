package com.attendance.module.chatbot.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.AttendanceStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.PayrollRevisionState;
import com.attendance.exception.AppException;
import com.attendance.module.adjustment.dto.PayrollAdjustmentCaseRequest;
import com.attendance.module.adjustment.service.LateRequestIntakeService;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.AttendanceLogRepository;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.attendance.service.TimesheetRequestGateService;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.contract.CancelSubmittedRequestContract;
import com.attendance.module.chatbot.engine.evaluator.provider.PayrollDomainAttributeProvider;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.chatbot.engine.tool.PayrollQueryTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.ApprovalDecisionRepository;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.RequestWithdrawalService;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.PayrollRun;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.payroll.service.SalaryAdvancePolicyService;
import com.attendance.module.payroll.service.SalaryAdvanceService;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.DigitalSignatureService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatbotPayrollAndWithdrawalTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private User employee;
    private User hrManager;
    private UserRepository userRepository;
    private DataScopeService dataScopeService;
    private ContractSalaryVersionRepository contractSalaryRepo;
    private TimesheetPeriodRepository periodRepo;
    private PayrollRunRepository runRepo;
    private PayrollRevisionRepository revRepo;
    private PayrollLineRepository lineRepo;
    private PayrollQueryTool payrollTool;
    private PayrollDomainAttributeProvider payrollProvider;

    @BeforeEach
    void setUp() {
        Department hrDept = Department.builder().id(16L).departmentCode("HR").departmentName("Phòng Nhân sự").build();
        employee = User.builder().id(1308L).fullName("Nhân viên Demo").email("emp@demo.local").role("ROLE_EMPLOYEE").departmentEntity(hrDept).build();
        hrManager = User.builder().id(19L).fullName("Trưởng phòng HR").email("hr@demo.local").role("ROLE_MANAGER").departmentEntity(hrDept).build();

        userRepository = mock(UserRepository.class);
        when(userRepository.findById(1308L)).thenReturn(Optional.of(employee));
        when(userRepository.findById(19L)).thenReturn(Optional.of(hrManager));
        when(userRepository.findAll()).thenReturn(List.of(employee, hrManager));

        dataScopeService = mock(DataScopeService.class);
        contractSalaryRepo = mock(ContractSalaryVersionRepository.class);
        periodRepo = mock(TimesheetPeriodRepository.class);
        runRepo = mock(PayrollRunRepository.class);
        revRepo = mock(PayrollRevisionRepository.class);
        lineRepo = mock(PayrollLineRepository.class);

        ChatbotQuerySupport support = new ChatbotQuerySupport(mapper);
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);

        payrollTool = new PayrollQueryTool(support);
        ReflectionTestUtils.setField(payrollTool, "contractSalaryVersionRepository", contractSalaryRepo);
        ReflectionTestUtils.setField(payrollTool, "timesheetPeriodRepository", periodRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollRunRepository", runRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollRevisionRepository", revRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollLineRepository", lineRepo);

        payrollProvider = new PayrollDomainAttributeProvider(contractSalaryRepo, userRepository);
        ReflectionTestUtils.setField(payrollProvider, "timesheetPeriodRepository", periodRepo);
        ReflectionTestUtils.setField(payrollProvider, "payrollRunRepository", runRepo);
        ReflectionTestUtils.setField(payrollProvider, "payrollRevisionRepository", revRepo);
        ReflectionTestUtils.setField(payrollProvider, "payrollLineRepository", lineRepo);
    }

    @Test
    @DisplayName("IL-126 (1): Hợp đồng có hiệu lực giữa tháng (2026-12-10) phải tra được ở ngày 2026-12-12, không rớt về mùng 1")
    void shouldResolveMidMonthContractSalaryAndKeepPayslipDistinct() throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 12);
        when(contractSalaryRepo.findEffectiveApproved(1308L, today))
                .thenReturn(List.of(ContractSalaryVersion.builder()
                        .id(2049L).userId(1308L)
                        .baseSalary(new BigDecimal("12000000.00"))
                        .effectiveDate(LocalDate.of(2026, 12, 10))
                        .build()));
        when(periodRepo.findByMonthAndYear(12, 2026)).thenReturn(Optional.empty());

        ToolExecutionContext ctx = new ToolExecutionContext(employee, today, Set.of(), null);
        JsonNode json = mapper.readTree(payrollTool.execute(ctx, Map.of("self", true, "month", 12, "year", 2026)));

        assertEquals("OK", json.get("status").asText());
        assertEquals(12000000.0, json.get("contractBaseSalaryVnd").asDouble(), 0.01);
        assertTrue(json.get("contractSalary").get("configured").asBoolean());
        assertEquals("2026-12-10", json.get("contractSalary").get("effectiveDate").asText());
        assertFalse(json.get("payslip").get("issued").asBoolean());
        assertEquals("NOT_ISSUED", json.get("payslip").get("status").asText());
    }

    @Test
    @DisplayName("IL-126 (2): Phân biệt revision CALCULATED (IN_REVIEW), APPROVED (ISSUED) và bỏ qua INVALIDATED")
    void shouldDistinguishCalculatedInReviewFromOfficialApprovedNetSalary() throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 12);
        TimesheetPeriod period = TimesheetPeriod.builder().id(10L).month(11).year(2026).build();
        PayrollRun run = PayrollRun.builder().id(20L).timesheetPeriodId(10L).build();
        PayrollRevision invalidatedRev = PayrollRevision.builder().id(30L).runId(20L).revisionNumber(3).state(PayrollRevisionState.INVALIDATED).build();
        PayrollRevision calcRev = PayrollRevision.builder().id(29L).runId(20L).revisionNumber(2).state(PayrollRevisionState.CALCULATED).build();
        PayrollRevision approvedRev = PayrollRevision.builder().id(28L).runId(20L).revisionNumber(1).state(PayrollRevisionState.APPROVED).build();

        PayrollLine calcLine = PayrollLine.builder().payrollRevisionId(29L).userId(1308L)
                .baseSalary(new BigDecimal("11000000")).netSalary(new BigDecimal("9500000")).build();
        PayrollLine approvedLine = PayrollLine.builder().payrollRevisionId(28L).userId(1308L)
                .baseSalary(new BigDecimal("10500000")).allowance(new BigDecimal("1000000"))
                .otSalary(BigDecimal.ZERO).employeeInsurance(new BigDecimal("1102500"))
                .deductions(BigDecimal.ZERO).advanceAmount(BigDecimal.ZERO)
                .netSalary(new BigDecimal("10397500")).build();

        when(periodRepo.findByMonthAndYear(11, 2026)).thenReturn(Optional.of(period));
        when(runRepo.findByTimesheetPeriodIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(run));
        when(revRepo.findByRunIdOrderByRevisionNumberDesc(20L)).thenReturn(List.of(invalidatedRev, calcRev, approvedRev));
        when(lineRepo.findByPayrollRevisionIdAndUserId(29L, 1308L)).thenReturn(Optional.of(calcLine));
        when(lineRepo.findByPayrollRevisionIdAndUserId(28L, 1308L)).thenReturn(Optional.of(approvedLine));

        // Khi có bản APPROVED -> trả bản chính thức (ưu tiên hơn CALCULATED và bỏ qua INVALIDATED)
        ToolExecutionContext ctx = new ToolExecutionContext(employee, today, Set.of(), null);
        JsonNode approvedJson = mapper.readTree(payrollTool.execute(ctx, Map.of("self", true, "month", 11, "year", 2026)));
        assertTrue(approvedJson.get("payslip").get("issued").asBoolean());
        assertEquals("ISSUED", approvedJson.get("payslip").get("status").asText());
        assertEquals(10397500.0, approvedJson.get("payslip").get("netSalaryVnd").asDouble(), 0.01);
        assertEquals(10500000.0, approvedJson.get("payslip").get("earnedBaseSalaryByWorkdaysVnd").asDouble(), 0.01);

        // Khi chỉ có CALCULATED -> trả IN_REVIEW, chưa coi là phiếu lương chính thức
        when(revRepo.findByRunIdOrderByRevisionNumberDesc(20L)).thenReturn(List.of(invalidatedRev, calcRev));
        JsonNode inReviewJson = mapper.readTree(payrollTool.execute(ctx, Map.of("self", true, "month", 11, "year", 2026)));
        assertFalse(inReviewJson.get("payslip").get("issued").asBoolean());
        assertEquals("IN_REVIEW", inReviewJson.get("payslip").get("status").asText());
        assertEquals(9500000.0, inReviewJson.get("payslip").get("provisionalNetSalaryVnd").asDouble(), 0.01);
    }

    @Test
    @DisplayName("IL-126 (3): HR có quyền contract:salary_read xem được lương hợp đồng nhân viên nhưng không lộ phiếu lương nếu thiếu payroll:read_all")
    void shouldAllowContractSalaryReadWithoutLeakingPayslip() throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 12);
        when(dataScopeService.canAccessUser(1308L, "contract:salary_read")).thenReturn(true);
        when(contractSalaryRepo.findEffectiveApproved(1308L, today))
                .thenReturn(List.of(ContractSalaryVersion.builder()
                        .id(2049L).userId(1308L)
                        .baseSalary(new BigDecimal("15000000"))
                        .effectiveDate(LocalDate.of(2026, 12, 10))
                        .build()));

        ToolExecutionContext hrCtx = new ToolExecutionContext(hrManager, today, Set.of(), null);
        JsonNode json = mapper.readTree(payrollTool.execute(hrCtx, Map.of("userId", 1308L, "month", 12, "year", 2026)));

        assertEquals("OK", json.get("status").asText());
        assertEquals(15000000.0, json.get("contractBaseSalaryVnd").asDouble(), 0.01);
        assertEquals("RESTRICTED", json.get("payslip").get("status").asText());
        assertFalse(json.get("payslip").get("issued").asBoolean());
    }

    @Test
    @DisplayName("IL-126 (4): PayrollDomainAttributeProvider tách bạch BASE_SALARY và NET_SALARY")
    void shouldSeparateBaseSalaryAndNetSalaryAttributes() {
        LocalDate novDate = LocalDate.of(2026, 11, 20);
        when(contractSalaryRepo.findEffectiveApproved(1308L, LocalDate.of(2026, 11, 30)))
                .thenReturn(List.of(ContractSalaryVersion.builder().userId(1308L).baseSalary(new BigDecimal("14000000")).build()));
        TimesheetPeriod period = TimesheetPeriod.builder().id(10L).month(11).year(2026).build();
        PayrollRun run = PayrollRun.builder().id(20L).timesheetPeriodId(10L).build();
        PayrollRevision approvedRev = PayrollRevision.builder().id(28L).runId(20L).revisionNumber(1).state(PayrollRevisionState.APPROVED).build();
        PayrollLine approvedLine = PayrollLine.builder().payrollRevisionId(28L).userId(1308L)
                .baseSalary(new BigDecimal("12727273")).netSalary(new BigDecimal("11800000")).build();

        when(periodRepo.findByMonthAndYear(11, 2026)).thenReturn(Optional.of(period));
        when(runRepo.findByTimesheetPeriodIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(run));
        when(revRepo.findByRunIdOrderByRevisionNumberDesc(20L)).thenReturn(List.of(approvedRev));
        when(lineRepo.findByPayrollRevisionIdAndUserId(28L, 1308L)).thenReturn(Optional.of(approvedLine));

        TimeWindow novWindow = TimeWindow.of(novDate, novDate, null);
        assertEquals(new BigDecimal("14000000"), payrollProvider.resolveAttribute(1308L, AttributeKey.BASE_SALARY, novWindow));
        assertEquals(new BigDecimal("11800000"), payrollProvider.resolveAttribute(1308L, AttributeKey.NET_SALARY, novWindow));
    }

    @Test
    @DisplayName("IL-127: Thu hồi đơn đổi ca, giải trình, tạm ứng, điểm danh từ xa & CancelSubmittedRequestContract")
    void shouldWithdrawPendingRequestsAndEnforceOwnershipGuard() {
        EmployeeRequestRepository empReqRepo = mock(EmployeeRequestRepository.class);
        AttendanceRepository attRepo = mock(AttendanceRepository.class);
        AttendanceLogRepository attLogRepo = mock(AttendanceLogRepository.class);
        ApprovalDecisionRepository decisionRepo = mock(ApprovalDecisionRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        TimesheetRequestGateService requestGate = mock(TimesheetRequestGateService.class);
        LateRequestIntakeService lateIntake = mock(LateRequestIntakeService.class);
        EntityManager em = mock(EntityManager.class);

        RequestWithdrawalService withdrawalService = new RequestWithdrawalService(
                empReqRepo, attRepo, attLogRepo, userRepository, decisionRepo,
                auditLogService, requestGate, lateIntake, em);

        // 1. Thu hồi đơn đổi ca PENDING thành công
        EmployeeRequest shiftReq = EmployeeRequest.builder()
                .id(101L).user(employee).requestType(EmployeeRequestType.SHIFT_CHANGE)
                .startDate(Date.valueOf("2026-12-15")).endDate(Date.valueOf("2026-12-15"))
                .reason("Đổi sang ca chiều").status(ApprovalStatus.PENDING)
                .payloadJson(EmployeeRequestPayload.toJson(new EmployeeRequestPayload.ShiftChangePayload(
                        null, null, 1L, "Ca sáng", 2L, "Ca chiều", "13:00-17:30", null, false, null, null, null, null)))
                .build();
        when(empReqRepo.findByIdAndRequestType(101L, EmployeeRequestType.SHIFT_CHANGE)).thenReturn(Optional.of(shiftReq));
        when(empReqRepo.save(any(EmployeeRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        var shiftDto = withdrawalService.cancelShiftChange(101L, employee, "Không cần đổi nữa");
        assertEquals("CANCELLED", shiftDto.getStatus());
        verify(auditLogService).record(eq("CANCEL_SHIFT_CHANGE_REQUEST"), eq("ShiftChangeRequest"), eq(101L), eq(employee), anyString(), contains("CANCELLED"));

        // 2. Không phải chủ đơn thì bị AUTH_FORBIDDEN
        AppException forbidden = assertThrows(AppException.class,
                () -> withdrawalService.cancelShiftChange(101L, hrManager, null));
        assertEquals(ErrorCode.AUTH_FORBIDDEN, forbidden.getErrorCode());

        // 3. Thu hồi điểm danh từ xa PENDING_REMOTE chưa có log/request -> xóa sạch để check-in lại
        Attendance pendingRemote = Attendance.builder()
                .id(202L).user(employee).date(Date.valueOf("2026-12-12"))
                .status(AttendanceStatus.PENDING_REMOTE).note("Làm việc tại nhà").build();
        when(attRepo.findByIdForUpdate(202L)).thenReturn(Optional.of(pendingRemote));
        when(empReqRepo.existsByAttendanceId(202L)).thenReturn(false);
        when(attLogRepo.existsByAttendanceId(202L)).thenReturn(false);

        withdrawalService.cancelRemoteCheckIn(202L, employee, "Đã đến văn phòng");
        verify(attRepo).delete(pendingRemote);

        // 4. Thu hồi tạm ứng PENDING
        SalaryAdvanceRepository saRepo = mock(SalaryAdvanceRepository.class);
        SalaryAdvancePolicyService saPolicySvc = mock(SalaryAdvancePolicyService.class);
        DigitalSignatureService sigSvc = mock(DigitalSignatureService.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("payroll_revisions"), eq(Integer.class), any(), any())).thenReturn(0);
        SalaryAdvanceService saService = new SalaryAdvanceService(
                saRepo, userRepository, dataScopeService, saPolicySvc, auditLogService, sigSvc, mapper, jdbc);

        SalaryAdvance pendingAdvance = SalaryAdvance.builder()
                .id(303L).user(employee).month(12).year(2026).amount(2000000L)
                .status(ApprovalStatus.PENDING).disbursementStatus("PENDING").reason("Chi tiêu cá nhân").build();
        when(saRepo.findById(303L)).thenReturn(Optional.of(pendingAdvance));
        when(saRepo.save(any(SalaryAdvance.class))).thenAnswer(inv -> inv.getArgument(0));

        var saDto = saService.cancelAdvance(303L, employee, "Không cần tạm ứng nữa");
        assertEquals("CANCELLED", saDto.getStatus());

        // 5. CancelSubmittedRequestContract: nhiều đơn -> hỏi làm rõ; lọc theo targetKind -> ra draft sẵn sàng thu hồi
        EmployeeRequest pendingLeave = EmployeeRequest.builder()
                .id(100L).user(employee).requestType(EmployeeRequestType.LEAVE)
                .startDate(Date.valueOf("2026-12-16")).endDate(Date.valueOf("2026-12-16"))
                .reason("Nghỉ việc riêng").status(ApprovalStatus.PENDING).build();
        when(empReqRepo.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(anyCollection(), eq(1308L)))
                .thenReturn(List.of(pendingLeave));
        when(saRepo.findByUserIdOrderByCreatedAtDesc(1308L)).thenReturn(List.of());
        when(attRepo.findByUserIdAndStatusOrderByDateDesc(1308L, AttendanceStatus.PENDING_REMOTE))
                .thenReturn(List.of(pendingRemote));

        CancelSubmittedRequestContract contract = new CancelSubmittedRequestContract(
                empReqRepo, saRepo, attRepo, withdrawalService, saService);

        ActionEvaluationResult ambiguous = contract.evaluatePrerequisites(employee, Map.of());
        assertFalse(ambiguous.valid(), "Có >1 đơn đang chờ mà chưa nêu loại thì phải hỏi làm rõ");
        assertTrue(ambiguous.advisoryFactText().contains("2 đơn chờ phê duyệt"));

        ActionEvaluationResult matched = contract.evaluatePrerequisites(employee, Map.of("targetKind", "REMOTE_CHECKIN"));
        assertTrue(matched.valid());
        assertEquals("REMOTE_CHECKIN", matched.enrichedSlots().get("resolvedKind"));
        assertEquals(202L, matched.enrichedSlots().get("resolvedId"));

        // Kiểm tra execution port của giải trình chấm công
        EmployeeRequest corrReq = EmployeeRequest.builder()
                .id(404L).user(employee).requestType(EmployeeRequestType.ATTENDANCE_CORRECTION)
                .attendance(pendingRemote).startDate(Date.valueOf("2026-12-12")).endDate(Date.valueOf("2026-12-12"))
                .reason("Quên chấm công ra").status(ApprovalStatus.PENDING).payloadJson("{}").build();
        when(empReqRepo.findByIdAndRequestType(404L, EmployeeRequestType.ATTENDANCE_CORRECTION)).thenReturn(Optional.of(corrReq));
        var corrDto = withdrawalService.cancelAttendanceCorrection(404L, employee, "Đã kiểm tra lại");
        assertEquals("CANCELLED", corrDto.status());
        verify(lateIntake).closeRejectedSource(PayrollAdjustmentCaseRequest.SourceKind.ATTENDANCE_CORRECTION, 404L, employee);
    }
}
