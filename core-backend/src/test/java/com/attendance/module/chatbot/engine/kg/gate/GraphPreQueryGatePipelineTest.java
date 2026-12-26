package com.attendance.module.chatbot.engine.kg.gate;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.graph.DomainGraphQueryService;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.StatutoryInsuranceFact;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.SystemFactsSnapshot;
import com.attendance.module.chatbot.engine.tool.*;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Hexagonal Pre-Query Gate Pipeline (Session, Input Integrity, Temporal Boundary)")
class GraphPreQueryGatePipelineTest {

    @Mock private BranchRepository branchRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private UserRepository userRepository;

    private final LocalDate today = LocalDate.of(2026, 12, 26);

    @Test
    @DisplayName("Chốt 1 (SessionGate): chặn user null hoặc tài khoản bị vô hiệu hóa")
    void shouldRejectNullOrInactiveUser() {
        GraphPreQueryGatePipeline pipeline = GraphPreQueryGatePipeline.defaultPipeline();

        GateDecision d1 = pipeline.evaluate(new PreQueryContext("PAYROLL", null, today, Map.of(), null, null, 12, 2026));
        assertFalse(d1.allowed());
        assertEquals("UNAUTHENTICATED", d1.statusCode());

        User disabled = User.builder().id(9L).fullName("Locked").status(AccountStatus.INACTIVE).build();
        GateDecision d2 = pipeline.evaluate(new PreQueryContext("PAYROLL", disabled, today, Map.of(), null, null, 12, 2026));
        assertFalse(d2.allowed());
        assertEquals("ACCOUNT_INACTIVE", d2.statusCode());
    }

    @Test
    @DisplayName("Chốt 2 (InputIntegrityGate): chặn ngày sai định dạng, tháng ngoài 1..12, và khoảng > 366 ngày")
    void shouldRejectInvalidDatesInvalidMonthAndOversizedRanges() {
        GraphPreQueryGatePipeline pipeline = GraphPreQueryGatePipeline.defaultPipeline();
        User active = User.builder().id(2L).fullName("Nguyễn Minh Anh").status(AccountStatus.ACTIVE).build();

        GateDecision badDate = pipeline.evaluate(new PreQueryContext(
                "ATTENDANCE", active, today, Map.of("startDate", "2026-02-30"), null, null, null, null));
        assertFalse(badDate.allowed());
        assertEquals("INVALID_INPUT", badDate.statusCode());

        GateDecision badMonth = pipeline.evaluate(new PreQueryContext(
                "PAYROLL", active, today, Map.of("month", 13, "year", 2026), null, null, 13, 2026));
        assertFalse(badMonth.allowed());
        assertEquals("INVALID_INPUT", badMonth.statusCode());

        GateDecision tooLong = pipeline.evaluate(new PreQueryContext(
                "ATTENDANCE", active, today, Map.of(),
                LocalDate.of(2024, 1, 1), LocalDate.of(2026, 12, 26), null, null));
        assertFalse(tooLong.allowed());
        assertEquals("RANGE_TOO_LARGE", tooLong.statusCode());
    }

    @Test
    @DisplayName("Chốt 3 (TemporalBoundaryGate): chặn PAYROLL/ATTENDANCE/OVERVIEW tương lai, cắt đuôi khoảng vắt qua hôm nay, cho phép SCHEDULE/LEAVE/POLICY tương lai")
    void shouldEnforceTemporalBoundariesAcrossRealizedAndPlanningDomains() {
        GraphPreQueryGatePipeline pipeline = GraphPreQueryGatePipeline.defaultPipeline();
        User active = User.builder().id(2L).fullName("Nguyễn Minh Anh").status(AccountStatus.ACTIVE).build();

        // PAYROLL tháng 01/2027 (tương lai so với 26/12/2026) -> CHẶN CỨNG
        GateDecision futurePayroll = pipeline.evaluate(new PreQueryContext(
                "PAYROLL", active, today, Map.of("month", 1, "year", 2027),
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), 1, 2027));
        assertFalse(futurePayroll.allowed());
        assertEquals("FUTURE_PERIOD_BLOCKED", futurePayroll.statusCode());
        assertTrue(futurePayroll.message().contains("01/2027"));

        // ATTENDANCE hoàn toàn trong tương lai (2027-01-01..2027-01-31) -> CHẶN CỨNG (không ép về today)
        GateDecision futureAtt = pipeline.evaluate(new PreQueryContext(
                "ATTENDANCE", active, today, Map.of(),
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), 1, 2027));
        assertFalse(futureAtt.allowed());
        assertEquals("FUTURE_DATE_BLOCKED", futureAtt.statusCode());

        // OVERVIEW ngày mai (2026-12-27) -> CHẶN CỨNG
        GateDecision futureOverview = pipeline.evaluate(new PreQueryContext(
                "OVERVIEW", active, today, Map.of(),
                LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 27), 12, 2026));
        assertFalse(futureOverview.allowed());
        assertEquals("FUTURE_DATE_BLOCKED", futureOverview.statusCode());

        // ATTENDANCE khoảng vắt qua hôm nay (01/12..31/12 khi hôm nay 26/12) -> CHO QUA và cắt endDate = 26/12
        GateDecision currentMonthAtt = pipeline.evaluate(new PreQueryContext(
                "ATTENDANCE", active, today, Map.of(),
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), 12, 2026));
        assertTrue(currentMonthAtt.allowed());
        assertEquals(LocalDate.of(2026, 12, 1), currentMonthAtt.adjustedStartDate());
        assertEquals(today, currentMonthAtt.adjustedEndDate());

        // SCHEDULE / LEAVE / POLICY tháng 01/2027 -> CHO QUA bình thường
        for (String planningDomain : List.of("SCHEDULE", "LEAVE", "POLICY")) {
            GateDecision d = pipeline.evaluate(new PreQueryContext(
                    planningDomain, active, today, Map.of(),
                    LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), 1, 2027));
            assertTrue(d.allowed(), "Miền kế hoạch " + planningDomain + " phải được phép tra cứu tương lai");
        }
    }

    @Test
    @DisplayName("DomainGraphQueryService chặn ngay tại biên Lõi Hexagon cho PAYROLL tháng 01/2027: 0 lần gọi Tool, 0 Blackboard, 0 systemFacts; nhưng giữ nguyên SCHEDULE khi hỏi kết hợp")
    @SuppressWarnings("unchecked")
    void shouldShortCircuitFuturePayrollAtHexagonalBoundaryWithoutCallingAdaptersOrLeakingFacts() {
        ObjectMapper objectMapper = new ObjectMapper();
        Branch hq = Branch.builder().id(1L).branchCode("TSC").branchName("Trụ sở chính").build();
        Department dept = Department.builder().id(1L).departmentCode("BGD").departmentName("Ban Giám đốc").branch(hq).build();
        User ceo = User.builder().id(2L).fullName("Nguyễn Minh Anh").branch(hq).departmentEntity(dept).status(AccountStatus.ACTIVE).build();

        when(branchRepository.findAll()).thenReturn(List.of(hq));
        when(departmentRepository.findAll()).thenReturn(List.of(dept));
        when(userRepository.findAll()).thenReturn(List.of(ceo));

        ChatbotQuerySupport support = new ChatbotQuerySupport(objectMapper);
        ReflectionTestUtils.setField(support, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(support, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        OrganizationGraphService orgGraph = new OrganizationGraphService(support);
        ReflectionTestUtils.setField(orgGraph, "branchRepository", branchRepository);
        ReflectionTestUtils.setField(orgGraph, "departmentRepository", departmentRepository);
        ReflectionTestUtils.setField(orgGraph, "userRepository", userRepository);

        PayrollQueryTool mockPayroll = mock(PayrollQueryTool.class);
        ScheduleQueryTool mockSchedule = mock(ScheduleQueryTool.class);
        when(mockSchedule.execute(any(), any())).thenReturn("{\"status\":\"OK\",\"scheduledShiftDays\":20}");

        DomainContextCoordinator mockCoordinator = mock(DomainContextCoordinator.class);
        GlobalFactsRegistry globalFacts = new GlobalFactsRegistry();
        globalFacts.putSnapshotForTest(LocalDate.of(2027, 1, 31), new SystemFactsSnapshot(
                LocalDate.of(2027, 1, 31),
                new StatutoryInsuranceFact(2L, LocalDate.of(2026, 7, 1), null,
                        new BigDecimal("0.08"), new BigDecimal("0.015"), new BigDecimal("0.01"),
                        new BigDecimal("0.175"), new BigDecimal("0.03"), new BigDecimal("0.01"),
                        new BigDecimal("50600000"), null),
                Map.of(), List.of(), null, System.currentTimeMillis()));

        DomainGraphQueryService service = new DomainGraphQueryService(orgGraph, support, objectMapper);
        ReflectionTestUtils.setField(service, "payrollQueryTool", mockPayroll);
        ReflectionTestUtils.setField(service, "scheduleQueryTool", mockSchedule);
        ReflectionTestUtils.setField(service, "domainContextCoordinator", mockCoordinator);
        ReflectionTestUtils.setField(service, "globalFactsRegistry", globalFacts);
        ReflectionTestUtils.setField(service, "preQueryGatePipeline", GraphPreQueryGatePipeline.defaultPipeline());

        ToolExecutionContext ctx = new ToolExecutionContext(ceo, today, Set.of(), null);

        // Case 1: Hỏi riêng PAYROLL tháng 01/2027 -> reject toàn bộ ở biên Lõi, 0 gọi PayrollQueryTool, 0 Blackboard, 0 systemFacts
        Map<String, Object> blockedOnly = service.query(ctx, Map.of("self", true, "focus", List.of("PAYROLL"), "month", 1, "year", 2027));
        assertEquals("FUTURE_PERIOD_BLOCKED", blockedOnly.get("status"));
        assertFalse(blockedOnly.containsKey("systemFacts"), "Không được rò systemFacts/hợp đồng khi kỳ lương tương lai bị chặn");
        assertFalse(blockedOnly.containsKey("linkedContext"), "Không được chạy Blackboard khi bị chặn tại cổng");
        verify(mockPayroll, never()).execute(any(), any());
        verify(mockCoordinator, never()).resolveCausalPreconditions(any(), any(), any(), any());

        // Case 2: Hỏi kết hợp [SCHEDULE, PAYROLL] tháng 01/2027 -> SCHEDULE chạy bình thường, PAYROLL bị chặn riêng ở cổng
        Map<String, Object> mixed = service.query(ctx, Map.of("self", true, "focus", List.of("SCHEDULE", "PAYROLL"), "month", 1, "year", 2027));
        assertEquals("OK", mixed.get("status"));
        Map<String, Object> results = (Map<String, Object>) mixed.get("results");
        assertEquals("OK", ((Map<?, ?>) results.get("SCHEDULE")).get("status"));
        assertEquals("FUTURE_PERIOD_BLOCKED", ((Map<?, ?>) results.get("PAYROLL")).get("status"));
        verify(mockSchedule, times(1)).execute(any(), any());
        verify(mockPayroll, never()).execute(any(), any());
    }
}
