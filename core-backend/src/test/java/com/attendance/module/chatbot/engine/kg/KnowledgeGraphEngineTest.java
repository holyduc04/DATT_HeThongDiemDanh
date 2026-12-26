package com.attendance.module.chatbot.engine.kg;

import com.attendance.enums.*;
import com.attendance.module.attendance.model.Attendance;
import com.attendance.module.attendance.repository.AttendanceRepository;
import com.attendance.module.auth.model.*;
import com.attendance.module.auth.repository.*;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.graph.DomainGraphQueryService;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.engine.kg.loader.AttendanceFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.CompensationFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.LeaveFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.ScheduleFacetLoader;
import com.attendance.module.chatbot.engine.kg.projector.UnitAttendanceProjector;
import com.attendance.module.chatbot.engine.tool.AttendanceQueryTool;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.chatbot.engine.tool.PayrollQueryTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.service.CompensationPolicyService;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("KnowledgeGraphEngine — Thống kê tập thể liên kết 4 miền & Session Anchor follow-up")
class KnowledgeGraphEngineTest {

    @Mock private BranchRepository branchRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private UserRepository userRepository;
    @Mock private DataScopeService dataScopeService;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private UserShiftScheduleRepository scheduleRepository;
    @Mock private EmployeeRequestRepository requestRepository;

    @Test
    @DisplayName("Liên kết ORG + SCHEDULE + LEAVE + ATTENDANCE trên 1 MaterializedSubgraph & kế thừa scope=COMPANY ở câu hỏi nối tiếp")
    @SuppressWarnings("unchecked")
    void shouldHydrateUnitSubgraphWithOrgScheduleLeaveAttendanceAndInheritFollowUpScope() {
        LocalDate date = LocalDate.of(2026, 12, 25);
        ObjectMapper objectMapper = new ObjectMapper();

        Branch hq = Branch.builder().id(1L).branchCode("TSC").branchName("Trụ sở chính").isHeadquarters(true).build();
        JobTitle mgrTitle = JobTitle.builder().id(1L).titleCode("DEPT_HEAD").titleName("Trưởng phòng").build();
        JobTitle empTitle = JobTitle.builder().id(2L).titleCode("STAFF").titleName("Chuyên viên").build();

        Department hrDept = Department.builder().id(3L).departmentCode("HR").departmentName("Phòng Nhân sự").branch(hq).build();
        Department techDept = Department.builder().id(4L).departmentCode("TECH").departmentName("Phòng Kỹ thuật").branch(hq).build();

        User hrManager = User.builder().id(19L).fullName("Đặng Hồng Nhung").email("nhung@demo.local")
                .status(AccountStatus.ACTIVE).branch(hq).departmentEntity(hrDept).jobTitleEntity(mgrTitle).build();
        hrDept.setManager(hrManager);
        hq.setManager(hrManager);

        User lateUser = User.builder().id(20L).fullName("Nguyễn Minh An").email("an@demo.local")
                .status(AccountStatus.ACTIVE).branch(hq).departmentEntity(techDept).jobTitleEntity(empTitle).build();
        User leaveUser = User.builder().id(21L).fullName("Lê Thu Hà").email("ha@demo.local")
                .status(AccountStatus.ACTIVE).branch(hq).departmentEntity(hrDept).jobTitleEntity(empTitle).build();
        User absentUser = User.builder().id(22L).fullName("Trần Quốc Bảo").email("bao@demo.local")
                .status(AccountStatus.ACTIVE).branch(hq).departmentEntity(techDept).jobTitleEntity(empTitle).build();

        when(branchRepository.findAll()).thenReturn(List.of(hq));
        when(departmentRepository.findAll()).thenReturn(List.of(hrDept, techDept));
        when(userRepository.findAll()).thenReturn(List.of(hrManager, lateUser, leaveUser, absentUser));
        when(dataScopeService.authorize(anyString(), any())).thenAnswer(inv -> "attendance:read_all".equals(inv.getArgument(0)));

        // Cả 4 người đều có ca ngày 25/12
        when(scheduleRepository.findByUserIdInAndScheduleDateBetween(anyCollection(), any(), any()))
                .thenReturn(List.of(
                        UserShiftSchedule.builder().user(hrManager).scheduleDate(Date.valueOf(date)).build(),
                        UserShiftSchedule.builder().user(lateUser).scheduleDate(Date.valueOf(date)).build(),
                        UserShiftSchedule.builder().user(leaveUser).scheduleDate(Date.valueOf(date)).build(),
                        UserShiftSchedule.builder().user(absentUser).scheduleDate(Date.valueOf(date)).build()
                ));

        // hrManager đúng giờ, lateUser đi muộn 08:22
        when(attendanceRepository.findByDateBetweenAndUserIdIn(any(), any(), anyCollection()))
                .thenReturn(List.of(
                        Attendance.builder().id(1L).user(hrManager).date(Date.valueOf(date))
                                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 7, 55)))
                                .status(AttendanceStatus.ON_TIME).build(),
                        Attendance.builder().id(2L).user(lateUser).date(Date.valueOf(date))
                                .checkInTime(Timestamp.valueOf(LocalDateTime.of(2026, 12, 25, 8, 22)))
                                .status(AttendanceStatus.LATE).build()
                ));

        // leaveUser có đơn nghỉ phép đã duyệt
        when(requestRepository.findOverlappingPeriod(anyCollection(), any(), any()))
                .thenReturn(List.of(
                        EmployeeRequest.builder().id(99L).user(leaveUser).requestType(EmployeeRequestType.LEAVE)
                                .status(ApprovalStatus.APPROVED).startDate(Date.valueOf(date)).endDate(Date.valueOf(date))
                                .reason("Việc gia đình").build()
                ));

        ChatbotQuerySupport support = new ChatbotQuerySupport(objectMapper);
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(support, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(support, "graphSecurityGate", new GraphSecurityGate(dataScopeService, null));

        OrganizationGraphService orgGraph = new OrganizationGraphService(support);
        ReflectionTestUtils.setField(orgGraph, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(orgGraph, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(orgGraph, "userRepository", userRepository);

        KnowledgeGraphEngine kgEngine = new KnowledgeGraphEngine(orgGraph, List.of(
                new ScheduleFacetLoader(scheduleRepository),
                new LeaveFacetLoader(requestRepository),
                new AttendanceFacetLoader(attendanceRepository)
        ));
        UnitAttendanceProjector projector = new UnitAttendanceProjector();

        AttendanceQueryTool attTool = new AttendanceQueryTool(support);
        ReflectionTestUtils.setField(attTool, "attendanceRepository", attendanceRepository);
        ReflectionTestUtils.setField(attTool, "knowledgeGraphEngine", kgEngine);
        ReflectionTestUtils.setField(attTool, "unitAttendanceProjector", projector);

        ConversationEntityMemory memory = new ConversationEntityMemory();
        DomainGraphQueryService graphQueryService = new DomainGraphQueryService(orgGraph, support, objectMapper);
        ReflectionTestUtils.setField(graphQueryService, "attendanceQueryTool", attTool);
        ReflectionTestUtils.setField(graphQueryService, "conversationEntityMemory", memory);

        ToolExecutionContext ctx1 = new ToolExecutionContext(hrManager, date, Set.of(1L), null);

        // Lượt 1: hỏi "trong phạm vi toàn công ty, có ai đi muộn" -> scope=COMPANY
        Map<String, Object> turn1 = graphQueryService.query(ctx1, Map.of(
                "focus", List.of("ATTENDANCE"),
                "scope", "COMPANY",
                "date", "2026-12-25"
        ));
        assertEquals("OK", turn1.get("status"));
        Map<String, Object> att1 = (Map<String, Object>) ((Map<String, Object>) turn1.get("results")).get("ATTENDANCE");
        Map<String, Object> summary = (Map<String, Object>) att1.get("unitSummary");
        assertEquals(4, ((Number) summary.get("totalEmployees")).intValue());
        assertEquals(2, ((Number) summary.get("presentCount")).intValue());
        assertEquals(1, ((Number) summary.get("lateCount")).intValue());
        assertEquals(1, ((Number) summary.get("approvedLeaveCount")).intValue());
        assertEquals(1, ((Number) summary.get("notCheckedInCount")).intValue());

        Map<String, Object> groups = (Map<String, Object>) att1.get("groups");
        List<Map<String, Object>> lateList = (List<Map<String, Object>>) groups.get("lateEmployees");
        assertEquals(1, lateList.size());
        assertEquals("Nguyễn Minh An", lateList.get(0).get("fullName"));
        assertEquals("Phòng Kỹ thuật", lateList.get(0).get("departmentName"));
        assertEquals("Trụ sở chính", lateList.get(0).get("branchName"));
        assertEquals("08:22", lateList.get(0).get("checkIn"));

        List<Map<String, Object>> leaveList = (List<Map<String, Object>>) groups.get("approvedLeaveEmployees");
        assertEquals(1, leaveList.size());
        assertEquals("Lê Thu Hà", leaveList.get(0).get("fullName"));
        assertEquals("Việc gia đình", leaveList.get(0).get("leaveReason"));
        assertEquals("Đặng Hồng Nhung", leaveList.get(0).get("managerName"));

        List<Map<String, Object>> notCheckedInList = (List<Map<String, Object>>) groups.get("notCheckedInEmployees");
        assertEquals(1, notCheckedInList.size());
        assertEquals("Trần Quốc Bảo", notCheckedInList.get(0).get("fullName"));
        assertEquals("Phòng Kỹ thuật", notCheckedInList.get(0).get("departmentName"));

        List<Map<String, Object>> deptBreakdown = (List<Map<String, Object>>) att1.get("departmentBreakdown");
        assertEquals(2, deptBreakdown.size());

        // Lượt 2: hỏi nối tiếp "thông tin những người vắng mặt như nào" -> LLM KHÔNG truyền scope
        // Backend tự kế thừa SubgraphAnchor(scope=COMPANY, date=2026-12-25) và trả đủ danh sách!
        ToolExecutionContext ctx2 = new ToolExecutionContext(hrManager, date, Set.of(1L), null);
        Map<String, Object> turn2 = graphQueryService.query(ctx2, Map.of(
                "focus", List.of("ATTENDANCE"),
                "date", "2026-12-25"
        ));
        assertEquals("OK", turn2.get("status"));
        Map<String, Object> att2 = (Map<String, Object>) ((Map<String, Object>) turn2.get("results")).get("ATTENDANCE");
        assertEquals("OK", att2.get("status"), "Lượt follow-up phải kế thừa scope=COMPANY thay vì trả EMPTY");
        Map<String, Object> groups2 = (Map<String, Object>) att2.get("groups");
        List<Map<String, Object>> notCheckedIn2 = (List<Map<String, Object>>) groups2.get("notCheckedInEmployees");
        assertEquals(1, notCheckedIn2.size());
        assertEquals("Trần Quốc Bảo", notCheckedIn2.get(0).get("fullName"));
        assertFalse(att2.containsKey("employees"), "Single-day query không được nhân đôi mảng employees khi đã có groups");

        // Kiểm chứng Subgraph Cache HIT ở lượt 2 (chỉ query DB 1 lần dù gọi 2 lượt trong 20s)
        verify(attendanceRepository, times(1)).findByDateBetweenAndUserIdIn(any(), any(), anyCollection());

        // Khi GraphMutationListener nhận sự kiện đổi Attendance -> tự invalidate cache ngay lập tức
        GraphMutationListener mutationListener = new GraphMutationListener();
        ReflectionTestUtils.setField(mutationListener, "organizationGraphService", orgGraph);
        ReflectionTestUtils.setField(mutationListener, "knowledgeGraphEngine", kgEngine);
        mutationListener.handleMutation(Attendance.builder().id(999L).build());

        ToolExecutionContext ctx3 = new ToolExecutionContext(hrManager, date, Set.of(1L), null);
        graphQueryService.query(ctx3, Map.of("focus", List.of("ATTENDANCE"), "date", "2026-12-25"));
        verify(attendanceRepository, times(2)).findByDateBetweenAndUserIdIn(any(), any(), anyCollection());
    }

    @Test
    @DisplayName("CompensationFacetLoader nối phụ cấp theo vai trò/miền (500k) + lương hợp đồng (15M) + bảo hiểm kể cả khi chưa chốt kỳ lương")
    void shouldResolveRoleAllowanceAndInsuranceViaKnowledgeGraphEvenBeforePayrollClosed() throws Exception {
        LocalDate date = LocalDate.of(2026, 12, 25);
        ObjectMapper objectMapper = new ObjectMapper();

        User hrManager = User.builder().id(19L).fullName("Đặng Hồng Nhung").status(AccountStatus.ACTIVE).build();
        User maKimDung = User.builder().id(1308L).fullName("Mã Kim Dũng").status(AccountStatus.ACTIVE).build();

        ContractSalaryVersionRepository contractRepo = mock(ContractSalaryVersionRepository.class);
        CompensationPolicyService compPolicySvc = mock(CompensationPolicyService.class);

        when(userRepository.findAll()).thenReturn(List.of(hrManager, maKimDung));
        when(dataScopeService.canAccessUser(eq(1308L), anyString())).thenReturn(true);
        when(contractRepo.findEffectiveApproved(eq(1308L), any())).thenReturn(List.of(
                ContractSalaryVersion.builder()
                        .id(50L).userId(1308L)
                        .baseSalary(new BigDecimal("15000000"))
                        .allowance(BigDecimal.ZERO)
                        .effectiveDate(LocalDate.of(2026, 12, 10))
                        .build()
        ));
        when(compPolicySvc.resolveAt(eq(maKimDung), any())).thenReturn(
                new CompensationPolicyService.Compensation(
                        50L, 9L, 1L, 1L, 13L, 13L,
                        new BigDecimal("15000000"),
                        new BigDecimal("500000"),
                        new BigDecimal("15500000"),
                        new BigDecimal("1627500"),
                        new BigDecimal("3332500")
                )
        );

        ChatbotQuerySupport support = new ChatbotQuerySupport(objectMapper);
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(support, "graphSecurityGate", new GraphSecurityGate(dataScopeService, null));

        CompensationFacetLoader compLoader = new CompensationFacetLoader(null, compPolicySvc, contractRepo, null);
        KnowledgeGraphEngine kgEngine = new KnowledgeGraphEngine(null, List.of(compLoader));

        PayrollQueryTool payrollTool = new PayrollQueryTool(support);
        ReflectionTestUtils.setField(payrollTool, "contractSalaryVersionRepository", contractRepo);
        ReflectionTestUtils.setField(payrollTool, "knowledgeGraphEngine", kgEngine);

        ToolExecutionContext ctx = new ToolExecutionContext(hrManager, date, Set.of(1L), null);
        String json = payrollTool.execute(ctx, Map.of("userName", "Mã Kim Dũng", "month", 12, "year", 2026));
        var root = objectMapper.readTree(json);

        assertEquals("OK", root.get("status").asText());
        assertEquals(15000000L, root.get("contractSalary").get("contractBaseSalaryVnd").asLong());
        assertEquals(500000L, root.get("allowance").get("effectiveMonthlyAllowanceVnd").asLong());
        assertEquals(500000L, root.get("allowance").get("rolePolicyAllowanceVnd").asLong());
        assertEquals(15500000L, root.get("insuranceAndContract").get("insuranceBasisVnd").asLong());
        assertEquals(1627500L, root.get("insuranceAndContract").get("employeeInsuranceMonthlyVnd").asLong());
        assertEquals("NOT_ISSUED", root.get("payslip").get("status").asText());
    }

    @Test
    @DisplayName("Thống kê lương toàn công ty tách bạch 3 tầng: Định mức hợp đồng vs Bảng lương kỳ APPROVED (Gross/Net/BH DN/Tổng chi phí) vs Lệnh chi")
    void shouldDistinguishContractBasePeriodPayrollNetAndEmployerCostForCompanyQuery() throws Exception {
        LocalDate date = LocalDate.of(2026, 12, 26);
        ObjectMapper objectMapper = new ObjectMapper();

        Department board = Department.builder().id(1L).departmentCode("BOD").departmentName("Ban Giám đốc").build();
        Department tech = Department.builder().id(2L).departmentCode("TECH").departmentName("Phòng Kỹ thuật").build();
        User ceo = User.builder().id(1L).fullName("Phạm Quốc Dũng").status(AccountStatus.ACTIVE).departmentEntity(board).build();
        User dev = User.builder().id(2L).fullName("Nguyễn Minh Anh").status(AccountStatus.ACTIVE).departmentEntity(tech).build();

        when(userRepository.findAll()).thenReturn(List.of(ceo, dev));
        when(dataScopeService.authorize(anyString(), any())).thenReturn(true);

        ContractSalaryVersionRepository contractRepo = mock(ContractSalaryVersionRepository.class);
        when(contractRepo.findEffectiveApproved(eq(1L), any())).thenReturn(List.of(
                ContractSalaryVersion.builder().id(10L).userId(1L).baseSalary(new BigDecimal("45000000")).allowance(BigDecimal.ZERO).build()));
        when(contractRepo.findEffectiveApproved(eq(2L), any())).thenReturn(List.of(
                ContractSalaryVersion.builder().id(11L).userId(2L).baseSalary(new BigDecimal("15000000")).allowance(new BigDecimal("1000000")).build()));

        var tpRepo = mock(com.attendance.module.attendance.repository.TimesheetPeriodRepository.class);
        var runRepo = mock(com.attendance.module.payroll.repository.PayrollRunRepository.class);
        var revRepo = mock(com.attendance.module.payroll.repository.PayrollRevisionRepository.class);
        var lineRepo = mock(com.attendance.module.payroll.repository.PayrollLineRepository.class);
        var disbRepo = mock(com.attendance.module.payroll.repository.BankDisbursementOrderRepository.class);

        when(tpRepo.findByMonthAndYear(12, 2026)).thenReturn(Optional.of(
                com.attendance.module.attendance.model.TimesheetPeriod.builder().id(100L).month(12).year(2026).build()));
        when(runRepo.findByTimesheetPeriodIdOrderByCreatedAtDesc(100L)).thenReturn(List.of(
                com.attendance.module.payroll.model.PayrollRun.builder().id(200L).build()));
        when(revRepo.findByRunIdOrderByRevisionNumberDesc(200L)).thenReturn(List.of(
                com.attendance.module.payroll.model.PayrollRevision.builder().id(7L).revisionNumber(4).state(PayrollRevisionState.CALCULATED).build(),
                com.attendance.module.payroll.model.PayrollRevision.builder().id(6L).revisionNumber(3).state(PayrollRevisionState.APPROVED).build()
        ));
        when(lineRepo.findByPayrollRevisionIdAndUserIdIn(eq(6L), anyCollection())).thenReturn(List.of(
                com.attendance.module.payroll.model.PayrollLine.builder()
                        .payrollRevisionId(6L).userId(1L)
                        .baseSalary(new BigDecimal("42000000")).allowance(new BigDecimal("3000000")).otSalary(BigDecimal.ZERO)
                        .employeeInsurance(new BigDecimal("4725000")).employerInsurance(new BigDecimal("9675000"))
                        .deductions(BigDecimal.ZERO).advanceAmount(BigDecimal.ZERO)
                        .netSalary(new BigDecimal("40275000")).build(),
                com.attendance.module.payroll.model.PayrollLine.builder()
                        .payrollRevisionId(6L).userId(2L)
                        .baseSalary(new BigDecimal("14000000")).allowance(new BigDecimal("1000000")).otSalary(BigDecimal.ZERO)
                        .employeeInsurance(new BigDecimal("1575000")).employerInsurance(new BigDecimal("3225000"))
                        .deductions(BigDecimal.ZERO).advanceAmount(BigDecimal.ZERO)
                        .netSalary(new BigDecimal("13425000")).build()
        ));
        when(disbRepo.findByPayrollRevisionId(6L)).thenReturn(Optional.of(
                com.attendance.module.payroll.model.BankDisbursementOrder.builder()
                        .orderCode("DISB-1-TEST").bankProvider("VIETINBANK")
                        .status(DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION)
                        .totalAmount(53700000L).totalRecipients(2).build()
        ));

        ChatbotQuerySupport support = new ChatbotQuerySupport(objectMapper);
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(support, "graphSecurityGate", new GraphSecurityGate(dataScopeService, null));

        KnowledgeGraphEngine kgEngine = new KnowledgeGraphEngine(null, List.of(
                new CompensationFacetLoader(null, null, contractRepo, null)));
        PayrollQueryTool payrollTool = new PayrollQueryTool(support);
        ReflectionTestUtils.setField(payrollTool, "contractSalaryVersionRepository", contractRepo);
        ReflectionTestUtils.setField(payrollTool, "timesheetPeriodRepository", tpRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollRunRepository", runRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollRevisionRepository", revRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollLineRepository", lineRepo);
        ReflectionTestUtils.setField(payrollTool, "bankDisbursementOrderRepository", disbRepo);
        ReflectionTestUtils.setField(payrollTool, "knowledgeGraphEngine", kgEngine);

        ToolExecutionContext ctx = new ToolExecutionContext(ceo, date, Set.of(), null);
        var root = objectMapper.readTree(payrollTool.execute(ctx, Map.of("scope", "COMPANY", "month", 12, "year", 2026)));

        assertEquals("OK", root.get("status").asText());
        // Tầng 1: Định mức hợp đồng = 60M + 1M phụ cấp
        assertEquals(60000000L, root.get("contractCompensation").get("totalContractBaseSalaryVnd").asLong());
        assertEquals(1000000L, root.get("contractCompensation").get("totalPolicyAllowanceVnd").asLong());
        // Tầng 2: Bảng lương kỳ Lần 3 APPROVED (Gross = 60M, Net = 53.7M, BH DN = 12.9M, Tổng chi phí DN = 72.9M)
        var pp = root.get("periodPayroll");
        assertTrue(pp.get("officiallyApproved").asBoolean());
        assertEquals(3, pp.get("revisionNumber").asInt());
        assertEquals(60000000L, pp.get("totalGrossSalaryVnd").asLong());
        assertEquals(53700000L, pp.get("totalNetPayableVnd").asLong());
        assertEquals(6300000L, pp.get("totalEmployeeInsuranceVnd").asLong());
        assertEquals(12900000L, pp.get("totalEmployerInsuranceVnd").asLong());
        assertEquals(72900000L, pp.get("totalEmployerCostVnd").asLong());
        // Tầng 3: Lệnh chi ngân hàng khớp Net = 53.7M
        assertEquals("DISB-1-TEST", root.get("disbursementOrder").get("orderCode").asText());
        assertEquals(53700000L, root.get("disbursementOrder").get("totalAmountVnd").asLong());
        // Phân rã theo phòng ban
        assertEquals(2, root.get("departmentBreakdown").size());
    }
}
