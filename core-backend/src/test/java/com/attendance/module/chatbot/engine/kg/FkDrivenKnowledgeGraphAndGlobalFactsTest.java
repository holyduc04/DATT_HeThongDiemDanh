package com.attendance.module.chatbot.engine.kg;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.PayrollRevisionState;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.graph.DomainGraphQueryService;
import com.attendance.module.chatbot.engine.graph.OrganizationGraphService;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.BranchWageFact;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.OvertimeRateFact;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.StatutoryInsuranceFact;
import com.attendance.module.chatbot.engine.kg.GlobalFactsRegistry.SystemFactsSnapshot;
import com.attendance.module.chatbot.engine.kg.GraphOntologyRegistry.ForeignKeyEdge;
import com.attendance.module.chatbot.engine.kg.loader.CompensationFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.SchemaDrivenFacetLoader;
import com.attendance.module.chatbot.engine.kg.loader.SchemaDrivenFacetLoader.DisbursementLink;
import com.attendance.module.chatbot.engine.kg.loader.SchemaDrivenFacetLoader.JoinedRow;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.PayrollRun;
import com.attendance.module.payroll.repository.*;
import com.attendance.module.payroll.service.CompensationPolicyService;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("FK-Driven Knowledge Graph, GlobalFactsRegistry, SQL Ordering & Query Planner Tests")
class FkDrivenKnowledgeGraphAndGlobalFactsTest {

    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private UserRepository userRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private DataScopeService dataScopeService;

    private GlobalFactsRegistry sampleGlobalFacts(LocalDate refDate) {
        GlobalFactsRegistry registry = new GlobalFactsRegistry();
        StatutoryInsuranceFact ins = new StatutoryInsuranceFact(
                2L,
                LocalDate.of(2026, 7, 1),
                null,
                new BigDecimal("0.08000"),
                new BigDecimal("0.01500"),
                new BigDecimal("0.01000"),
                new BigDecimal("0.17500"),
                new BigDecimal("0.03000"),
                new BigDecimal("0.01000"),
                new BigDecimal("50600000.00"),
                "Luật BHXH 41/2024/QH15; Luật BHYT 51/2024/QH15; Luật Việc làm 74/2025/QH15"
        );
        BranchWageFact hqWage = new BranchWageFact(
                2L, 1L, "Trụ sở chính",
                new BigDecimal("5310000.00"),
                new BigDecimal("106200000.00"),
                LocalDate.of(2026, 1, 1),
                null,
                "NĐ 293/2025/NĐ-CP"
        );
        List<OvertimeRateFact> ot = List.of(
                new OvertimeRateFact(5L, "HOLIDAY", "DAY", new BigDecimal("3.00"), 1L, "Quy chế thời gian làm việc", null),
                new OvertimeRateFact(6L, "HOLIDAY", "NIGHT", new BigDecimal("3.90"), 1L, "Quy chế thời gian làm việc", null)
        );
        registry.putSnapshotForTest(refDate, new SystemFactsSnapshot(
                refDate, ins, Map.of(1L, hqWage), ot, null, System.currentTimeMillis()));
        return registry;
    }

    @Test
    @DisplayName("SchemaDrivenFacetLoader tự sinh 1 câu LEFT JOIN đúng thứ tự Driving Table + eq trước IN từ cạnh FK của Ontology")
    void shouldGenerateOrderedManyToOneLeftJoinSqlFromOntologyForeignKeys() {
        GraphOntologyRegistry ontology = new GraphOntologyRegistry();
        ontology.registerTableColumnsAndFkForTest(
                "payroll_lines",
                List.of("id", "payroll_revision_id", "user_id", "insurance_rule_id", "branch_wage_rule_id", "net_salary"),
                List.of(
                        new ForeignKeyEdge("payroll_lines", "insurance_rule_id", "statutory_insurance_rules", "id"),
                        new ForeignKeyEdge("payroll_lines", "branch_wage_rule_id", "branch_wage_rules", "id")
                )
        );
        ontology.registerTableColumnsAndFkForTest(
                "statutory_insurance_rules",
                List.of("id", "employee_social_rate", "employee_health_rate", "employee_unemployment_rate", "social_health_maximum_basis"),
                List.of()
        );
        ontology.registerTableColumnsAndFkForTest(
                "branch_wage_rules",
                List.of("id", "minimum_monthly_wage", "unemployment_maximum_basis"),
                List.of()
        );

        Map<String, Object> fakeDbRow = new LinkedHashMap<>();
        fakeDbRow.put("base__id", 101L);
        fakeDbRow.put("base__net_salary", new BigDecimal("42634286"));
        fakeDbRow.put("fk0__employee_social_rate", new BigDecimal("0.08000"));
        fakeDbRow.put("fk0__social_health_maximum_basis", new BigDecimal("50600000"));
        fakeDbRow.put("fk1__unemployment_maximum_basis", new BigDecimal("106200000"));

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        when(jdbcTemplate.queryForList(sqlCaptor.capture(), any(Object[].class))).thenReturn(List.of(fakeDbRow));

        SchemaDrivenFacetLoader loader = new SchemaDrivenFacetLoader(ontology, jdbcTemplate);
        List<JoinedRow> rows = loader.queryWithManyToOneJoins(
                "payroll_lines",
                "payroll_revision_id", 10L,
                "user_id", List.of(2L),
                Set.of("statutory_insurance_rules", "branch_wage_rules"));

        assertEquals(1, rows.size());
        String sql = sqlCaptor.getValue();
        // Kiểm chứng đúng thứ tự câu lệnh SQL: Driving Table đứng đầu -> LEFT JOIN N->1 -> WHERE eq trước IN
        assertTrue(sql.contains("FROM payroll_lines base"), "Driving table phải đứng đầu sau FROM: " + sql);
        assertTrue(sql.contains("LEFT JOIN statutory_insurance_rules fk0 ON fk0.id = base.insurance_rule_id"), sql);
        assertTrue(sql.contains("LEFT JOIN branch_wage_rules fk1 ON fk1.id = base.branch_wage_rule_id"), sql);
        assertTrue(sql.contains("WHERE base.payroll_revision_id = ? AND base.user_id IN (?)"),
                "Điều kiện bằng (=) phải đứng trước IN trong WHERE: " + sql);

        JoinedRow row = rows.get(0);
        assertEquals(new BigDecimal("42634286"), row.baseRow().get("netSalary"));
        assertEquals(new BigDecimal("0.08000"), row.linked("statutory_insurance_rules").get("employeeSocialRate"));
        assertEquals(new BigDecimal("106200000"), row.linked("branch_wage_rules").get("unemploymentMaximumBasis"));
    }

    @Test
    @DisplayName("Truy vấn bank_disbursement_orders LEFT JOIN disbursement_items đặt bộ lọc bảng phải trong mệnh đề ON")
    @SuppressWarnings("unchecked")
    void shouldPlaceRightTableFiltersInsideLeftJoinOnClauseForDisbursement() {
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        DisbursementLink fakeLink = new DisbursementLink(10L, 3L, "DISB-1-1798266186914", "DRAFT",
                2L, "RESERVED", new BigDecimal("42634286"), null);
        when(jdbcTemplate.query(sqlCaptor.capture(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(fakeLink));

        SchemaDrivenFacetLoader loader = new SchemaDrivenFacetLoader(null, jdbcTemplate);
        Map<Long, List<DisbursementLink>> res = loader.queryDisbursementLinks(List.of(10L), List.of(2L));

        String sql = sqlCaptor.getValue();
        int onIdx = sql.indexOf("ON di.order_id = bdo.id");
        int filterIdx = sql.indexOf("di.recipient_user_id IN (?)");
        int whereIdx = sql.indexOf("WHERE bdo.payroll_revision_id IN (?)");
        assertTrue(onIdx > 0 && filterIdx > onIdx && filterIdx < whereIdx,
                "Bộ lọc bảng phải (di.recipient_user_id) phải nằm trong mệnh đề ON trước WHERE: " + sql);
        assertEquals("DRAFT", res.get(10L).get(0).orderStatus());
        assertEquals("RESERVED", res.get(10L).get(0).itemStatus());
    }

    @Test
    @DisplayName("CompensationFacetLoader + GlobalFactsRegistry tách chính xác 3 quỹ BHXH/BHYT/BHTN và tỷ lệ % thật")
    void shouldComputeExactPerFundInsuranceBreakdownFromGlobalFacts() {
        LocalDate refDate = LocalDate.of(2026, 11, 30);
        GlobalFactsRegistry globalFacts = sampleGlobalFacts(refDate);

        Branch hq = Branch.builder().id(1L).branchCode("TSC").branchName("Trụ sở chính").build();
        User ceo = User.builder().id(2L).fullName("Nguyễn Minh Anh").branch(hq).status(AccountStatus.ACTIVE).build();

        ContractSalaryVersionRepository contractRepo = mock(ContractSalaryVersionRepository.class);
        when(contractRepo.findEffectiveApproved(2L, refDate)).thenReturn(List.of(
                ContractSalaryVersion.builder().id(5L).userId(2L).baseSalary(new BigDecimal("45000000"))
                        .allowance(BigDecimal.ZERO).effectiveDate(LocalDate.of(2026, 10, 11)).build()
        ));
        CompensationPolicyService compPolicy = mock(CompensationPolicyService.class);
        when(compPolicy.resolveAt(ceo, refDate)).thenReturn(new CompensationPolicyService.Compensation(
                5L, 3L, 2L, 2L, 3L, 2L,
                new BigDecimal("45000000"), new BigDecimal("3000000"),
                new BigDecimal("48000000"), new BigDecimal("5040000"), new BigDecimal("10320000")
        ));

        SchemaDrivenFacetLoader mockSchema = mock(SchemaDrivenFacetLoader.class);
        doAnswer(inv -> {
            MaterializedSubgraph sg = inv.getArgument(0);
            UserNodeState node = sg.getNode(2L);
            node.putDynamicFacet("insuranceEnrollment", Map.of(
                    "contractKind", "LABOR_CONTRACT",
                    "contractReference", "HDLD-CEO001",
                    "socialInsurance", true,
                    "healthInsurance", true,
                    "unemploymentInsurance", true,
                    "pensionRecipient", false
            ));
            return null;
        }).when(mockSchema).hydrateDomain(any(), eq("PAYROLL"));

        CompensationFacetLoader loader = new CompensationFacetLoader(mockSchema, compPolicy, contractRepo, null, globalFacts);
        MaterializedSubgraph subgraph = new MaterializedSubgraph(ceo, null, LocalDate.of(2026, 11, 1), refDate, refDate);
        subgraph.addNode(new UserNodeState(ceo, "Tổng Giám đốc", 1L, "Ban Giám đốc", 1L, "Trụ sở chính", null));
        loader.hydrate(subgraph);

        @SuppressWarnings("unchecked")
        Map<String, Object> comp = (Map<String, Object>) subgraph.getNode(2L).getDynamicFacet("compensation");
        @SuppressWarnings("unchecked")
        Map<String, Object> ins = (Map<String, Object>) comp.get("insuranceAndContract");
        assertNotNull(ins);
        assertEquals(List.of("Bảo hiểm xã hội (BHXH)", "Bảo hiểm y tế (BHYT)", "Bảo hiểm thất nghiệp (BHTN)"),
                ins.get("enrolledTypes"));
        @SuppressWarnings("unchecked")
        Map<String, Object> empBreak = (Map<String, Object>) ins.get("employeeMonthlyBreakdownVnd");
        assertEquals(new BigDecimal("3840000"), empBreak.get("socialInsurance"));
        assertEquals(new BigDecimal("720000"), empBreak.get("healthInsurance"));
        assertEquals(new BigDecimal("480000"), empBreak.get("unemploymentInsurance"));
        assertEquals(new BigDecimal("5040000"), empBreak.get("total"));
        assertNotNull(ins.get("statutoryRates"));
        assertNotNull(ins.get("branchWageRule"));
    }

    @Test
    @DisplayName("PayrollQueryTool gắn đúng isPaid=false khi bản lương APPROVED nhưng lệnh chi vẫn DRAFT")
    void shouldExposeNotPaidYetWhenRevisionApprovedButDisbursementDraft() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        LocalDate today = LocalDate.of(2026, 12, 26);

        Branch hq = Branch.builder().id(1L).branchCode("TSC").branchName("Trụ sở chính").build();
        User ceo = User.builder().id(2L).fullName("Nguyễn Minh Anh").branch(hq).status(AccountStatus.ACTIVE).build();
        when(userRepository.findById(2L)).thenReturn(Optional.of(ceo));
        when(dataScopeService.authorize(anyString(), any())).thenReturn(true);

        TimesheetPeriodRepository tpRepo = mock(TimesheetPeriodRepository.class);
        PayrollRunRepository runRepo = mock(PayrollRunRepository.class);
        PayrollRevisionRepository revRepo = mock(PayrollRevisionRepository.class);
        PayrollLineRepository lineRepo = mock(PayrollLineRepository.class);
        BankDisbursementOrderRepository disbRepo = mock(BankDisbursementOrderRepository.class);

        when(tpRepo.findByMonthAndYear(11, 2026)).thenReturn(Optional.of(
                TimesheetPeriod.builder().id(2L).month(11).year(2026).build()));
        when(runRepo.findByTimesheetPeriodIdOrderByCreatedAtDesc(2L)).thenReturn(List.of(
                PayrollRun.builder().id(4L).build()));
        when(revRepo.findByRunIdOrderByRevisionNumberDesc(4L)).thenReturn(List.of(
                PayrollRevision.builder().id(10L).revisionNumber(1).state(PayrollRevisionState.APPROVED).build()));
        when(lineRepo.findByPayrollRevisionIdAndUserId(10L, 2L)).thenReturn(Optional.of(
                PayrollLine.builder().id(50L).payrollRevisionId(10L).userId(2L)
                        .baseSalary(new BigDecimal("44694643")).allowance(new BigDecimal("2979643"))
                        .otSalary(BigDecimal.ZERO).employeeInsurance(new BigDecimal("5040000"))
                        .employerInsurance(new BigDecimal("10320000")).deductions(BigDecimal.ZERO)
                        .advanceAmount(BigDecimal.ZERO).netSalary(new BigDecimal("42634286")).build()));

        SchemaDrivenFacetLoader mockSchema = mock(SchemaDrivenFacetLoader.class);
        when(mockSchema.queryWithManyToOneJoins(eq("payroll_lines"), eq("payroll_revision_id"), eq(10L),
                eq("user_id"), eq(List.of(2L)), anySet())).thenReturn(List.of());
        when(mockSchema.queryDisbursementLinks(eq(List.of(10L)), eq(List.of(2L)))).thenReturn(Map.of(
                10L, List.of(new DisbursementLink(10L, 3L, "DISB-1-1798266186914", "DRAFT",
                        2L, "RESERVED", new BigDecimal("42634286"), null))
        ));

        ChatbotQuerySupport support = new ChatbotQuerySupport(objectMapper);
        ReflectionTestUtils.setField(support, "userRepository", userRepository);
        ReflectionTestUtils.setField(support, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(support, "graphSecurityGate", new GraphSecurityGate(dataScopeService, null));

        PayrollQueryTool payrollTool = new PayrollQueryTool(support);
        ReflectionTestUtils.setField(payrollTool, "timesheetPeriodRepository", tpRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollRunRepository", runRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollRevisionRepository", revRepo);
        ReflectionTestUtils.setField(payrollTool, "payrollLineRepository", lineRepo);
        ReflectionTestUtils.setField(payrollTool, "bankDisbursementOrderRepository", disbRepo);
        ReflectionTestUtils.setField(payrollTool, "schemaDrivenFacetLoader", mockSchema);

        ToolExecutionContext ctx = new ToolExecutionContext(ceo, today, Set.of(), null);
        var root = objectMapper.readTree(payrollTool.execute(ctx, Map.of("self", true, "month", 11, "year", 2026)));

        var payslip = root.get("payslip");
        assertTrue(payslip.get("issued").asBoolean());
        assertFalse(payslip.get("isPaid").asBoolean(), "Lệnh chi DRAFT tuyệt đối không được báo isPaid=true");
        assertEquals("NOT_PAID_YET", payslip.get("paymentStatus").asText());
        assertEquals("DRAFT", payslip.get("disbursementOrder").get("status").asText());
        assertEquals("RESERVED", payslip.get("disbursementOrder").get("itemStatus").asText());
        assertTrue(payslip.get("paymentStatusLabel").asText().contains("Chưa chi trả qua ngân hàng"));
        assertTrue(payslip.get("paymentStatusLabel").asText().contains("Nháp chờ ký duyệt"));
    }

    @Test
    @DisplayName("PolicySearchTool trả thông số GlobalFactsRegistry khi PDF không khớp câu hỏi về tỷ lệ bảo hiểm")
    void shouldReturnGlobalSystemFactsWhenPdfHasNoMatchForInsuranceRates() {
        LocalDate today = LocalDate.of(2026, 12, 26);
        GlobalFactsRegistry globalFacts = sampleGlobalFacts(today);

        PolicyEmbeddingService mockEmbedding = mock(PolicyEmbeddingService.class);
        when(mockEmbedding.searchRelevantChunks(anyString(), anyCollection(), anyInt(), anyDouble())).thenReturn(List.of());

        PolicySearchTool policyTool = new PolicySearchTool();
        ReflectionTestUtils.setField(policyTool, "embeddingService", mockEmbedding);
        ReflectionTestUtils.setField(policyTool, "globalFactsRegistry", globalFacts);

        User user = User.builder().id(2L).fullName("Nguyễn Minh Anh").build();
        ToolExecutionContext ctx = new ToolExecutionContext(user, today, Set.of(1L), null);

        String result = policyTool.execute(ctx, Map.of("query", "tỷ lệ bảo hiểm xã hội"));
        assertFalse(result.startsWith("NO_POLICY_MATCH"), "Không được trả NO_POLICY_MATCH khi GlobalFactsRegistry có số liệu: " + result);
        assertTrue(result.contains("BHXH 8%"), result);
        assertTrue(result.contains("BHYT 1.5%"), result);
        assertTrue(result.contains("BHTN 1%"), result);
        assertTrue(result.contains("50.600.000"), result);
        assertTrue(result.contains("KHÔNG phải lương cơ sở"), result);
    }

    @Test
    @DisplayName("DomainGraphQueryService Query Planner cắt tỉa SCHEDULE/LEAVE khi PAYROLL đã ISSUED và đính kèm systemFacts")
    void shouldPruneHeavyBlackboardContributorsWhenPayslipIssuedAndAttachSystemFacts() {
        LocalDate today = LocalDate.of(2026, 12, 26);
        LocalDate novEnd = LocalDate.of(2026, 11, 30);
        ObjectMapper objectMapper = new ObjectMapper();
        GlobalFactsRegistry globalFacts = sampleGlobalFacts(novEnd);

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

        PayrollQueryTool mockPayrollTool = mock(PayrollQueryTool.class);
        when(mockPayrollTool.execute(any(), any())).thenReturn(
                "{\"status\":\"OK\",\"payslip\":{\"issued\":true,\"isPaid\":false,\"netSalaryVnd\":42634286}}");

        DomainContextContributor scheduleContrib = mock(DomainContextContributor.class);
        when(scheduleContrib.domain()).thenReturn("SCHEDULE");
        when(scheduleContrib.causalOrder()).thenReturn(10);
        when(scheduleContrib.enrichesDomains()).thenReturn(Set.of("PAYROLL"));
        when(scheduleContrib.requiredInputKeys()).thenReturn(Set.of(DomainContextRequest.KEY_USER_ID));

        DomainContextContributor leaveContrib = mock(DomainContextContributor.class);
        when(leaveContrib.domain()).thenReturn("LEAVE");
        when(leaveContrib.causalOrder()).thenReturn(20);
        when(leaveContrib.enrichesDomains()).thenReturn(Set.of("PAYROLL"));
        when(leaveContrib.requiredInputKeys()).thenReturn(Set.of(DomainContextRequest.KEY_USER_ID));

        DomainContextCoordinator coordinator = new DomainContextCoordinator(
                List.of(scheduleContrib, leaveContrib), support);

        DomainGraphQueryService service = new DomainGraphQueryService(orgGraph, support, objectMapper);
        ReflectionTestUtils.setField(service, "domainContextCoordinator", coordinator);
        ReflectionTestUtils.setField(service, "payrollQueryTool", mockPayrollTool);
        ReflectionTestUtils.setField(service, "globalFactsRegistry", globalFacts);

        ToolExecutionContext ctx = new ToolExecutionContext(ceo, today, Set.of(), null);
        Map<String, Object> resp = service.query(ctx, Map.of("self", true, "focus", List.of("PAYROLL"), "month", 11, "year", 2026));

        // Kiểm chứng Query Planner đã cắt tỉa SCHEDULE & LEAVE trước khi gọi DB
        verify(scheduleContrib, never()).contribute(any());
        verify(leaveContrib, never()).contribute(any());
        // Kiểm chứng tầng Global System Facts được đính kèm dùng chung
        assertTrue(resp.containsKey("systemFacts"));
        @SuppressWarnings("unchecked")
        Map<String, Object> sysFacts = (Map<String, Object>) resp.get("systemFacts");
        assertTrue(sysFacts.containsKey("statutoryInsuranceRule"));
        assertTrue(sysFacts.containsKey("branchWageRule"));
    }
}
