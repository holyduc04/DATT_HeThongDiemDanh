package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.compiler.StructuredQueryPlanDecoder;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.logic.QuantifierType;
import com.attendance.module.chatbot.engine.logic.QueryOp;
import com.attendance.module.chatbot.engine.relation.SubjectPipeline;
import com.attendance.module.chatbot.engine.relation.SubjectPipelineResolver;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Bộ đánh giá đa kịch bản (Scenario Matrix Evaluation) cho Chatbot Engine & Prompt Pipeline.
 */
class ChatbotScenarioEvaluationTest {

    private StructuredQueryPlanDecoder decoder;
    private SemanticConditionCompiler compiler;
    private SubjectPipelineResolver resolver;
    private AttributeDataProvider dataProvider;
    private QueryPlanExecutor executor;

    private PolicyChatService chatService;
    private GeminiChatClient chatClient;
    private PolicyEmbeddingService embeddingService;
    private PolicyRepository policyRepository;
    private User currentUser;
    private Department dept;

    @BeforeEach
    void setUp() {
        decoder = new StructuredQueryPlanDecoder(new ObjectMapper());
        compiler = mock(SemanticConditionCompiler.class);
        resolver = mock(SubjectPipelineResolver.class);
        ConditionTreeEvaluator evaluator = mock(ConditionTreeEvaluator.class);
        dataProvider = mock(AttributeDataProvider.class);
        UserRepository userRepository = mock(UserRepository.class);
        DataScopeService dataScopeService = mock(DataScopeService.class);
        BranchRepository branchRepository = mock(BranchRepository.class);
        DepartmentRepository departmentRepository = mock(DepartmentRepository.class);
        EntitySchemaRegistry schemaRegistry = new EntitySchemaRegistry(branchRepository, departmentRepository, userRepository, dataScopeService);

        dept = Department.builder().id(10L).departmentName("Ban Giám đốc").build();
        currentUser = User.builder()
                .id(1L)
                .fullName("Phạm Quốc Dũng")
                .email("admin@congty.com")
                .role("ROLE_ADMIN")
                .departmentEntity(dept)
                .build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(dataScopeService.canAccessUser(any(), any())).thenReturn(true);

        executor = new QueryPlanExecutor(
                compiler, resolver, evaluator, dataProvider, userRepository, dataScopeService,
                new ConversationEntityMemory(), schemaRegistry
        );

        embeddingService = mock(PolicyEmbeddingService.class);
        policyRepository = mock(PolicyRepository.class);
        chatClient = mock(GeminiChatClient.class);
        AuthenticatedUserService authenticatedUserService = mock(AuthenticatedUserService.class);
        when(authenticatedUserService.getCurrentUser()).thenReturn(currentUser);

        Policy defaultPolicy = Policy.builder()
                .id(1L)
                .title("Quy chế nội bộ")
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(defaultPolicy));
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(defaultPolicy));

        chatService = new PolicyChatService(
                embeddingService, chatClient, policyRepository, authenticatedUserService, executor
        );
    }

    // ==================== 1. MA TRẬN TIMEWINDOW & QUANTIFIER ====================

    static Stream<Arguments> timeWindowAndQuantifierScenarios() {
        LocalDate now = LocalDate.now();
        LocalDate lastWeekStart = now.minusWeeks(1).with(DayOfWeek.MONDAY);
        LocalDate lastWeekEnd = now.minusWeeks(1).with(DayOfWeek.SUNDAY);
        LocalDate nextMonth = now.plusMonths(1);
        int prevYear = now.getYear() - 1;

        return Stream.of(
                Arguments.of("Hôm nay (DAY=0) + SELF VERIFY bị gán nhầm UNIVERSAL_ALL",
                        """
                        {"seedType":"SELF","quantifier":"UNIVERSAL_ALL","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"BASE_SALARY","queryOp":"VERIFY","claimedValue":20000000,"timeWindow":{"unit":"DAY","offset":0}}]}
                        """,
                        QuantifierType.INDIVIDUAL_LIST, now, now, false),
                Arguments.of("Hôm qua (DAY=-1) + NAMED_USER VERIFY bị gán nhầm EXISTS_ANY",
                        """
                        {"seedType":"NAMED_USER","seedName":"Nguyễn Văn A","quantifier":"EXISTS_ANY","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"CHECKIN_STATUS","queryOp":"VERIFY","claimedValue":"CHECKED_IN","timeWindow":{"unit":"DAY","offset":-1}}]}
                        """,
                        QuantifierType.INDIVIDUAL_LIST, now.minusDays(1), now.minusDays(1), false),
                Arguments.of("Ngày mai (DAY=+1) + CONTEXT_USER ASK bị gán nhầm UNIVERSAL_ALL",
                        """
                        {"seedType":"CONTEXT_USER","quantifier":"UNIVERSAL_ALL","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"ASSIGNED_SHIFT","queryOp":"ASK","timeWindow":{"unit":"DAY","offset":1}}]}
                        """,
                        QuantifierType.INDIVIDUAL_LIST, now.plusDays(1), now.plusDays(1), false),
                Arguments.of("Tuần trước (WEEK=-1)",
                        """
                        {"seedType":"SELF","quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"CHECKIN_STATUS","queryOp":"ASK","timeWindow":{"unit":"WEEK","offset":-1}}]}
                        """,
                        QuantifierType.INDIVIDUAL_LIST, lastWeekStart, lastWeekEnd, true),
                Arguments.of("Tháng sau (MONTH=+1)",
                        """
                        {"seedType":"SELF","quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"ASSIGNED_SHIFT","queryOp":"ASK","timeWindow":{"unit":"MONTH","offset":1}}]}
                        """,
                        QuantifierType.INDIVIDUAL_LIST, nextMonth.withDayOfMonth(1), nextMonth.withDayOfMonth(nextMonth.lengthOfMonth()), true),
                Arguments.of("Năm trước (YEAR=-1)",
                        """
                        {"seedType":"SELF","quantifier":"UNIVERSAL_ALL","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"PAYSLIP_SUMMARY","queryOp":"ASK","timeWindow":{"unit":"YEAR","offset":-1}}]}
                        """,
                        QuantifierType.INDIVIDUAL_LIST, LocalDate.of(prevYear, 1, 1), LocalDate.of(prevYear, 12, 31), true),
                Arguments.of("Khoảng đảo ngược startDate > endDate tự chuẩn hóa",
                        """
                        {"seedType":"SELF","quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"ASSIGNED_SHIFT","queryOp":"ASK","timeWindow":{"startDate":"2026-11-12","endDate":"2026-11-02"}}]}
                        """,
                        QuantifierType.INDIVIDUAL_LIST, LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 12), true),
                Arguments.of("SELF + COUNT giữ nguyên COUNT",
                        """
                        {"seedType":"SELF","quantifier":"COUNT","relationConditions":[],"conditionTree":null,
                         "projections":[{"attribute":"MONTHLY_LATE_COUNT","queryOp":"COUNT","timeWindow":{"unit":"MONTH","offset":0}}]}
                        """,
                        QuantifierType.COUNT, now.withDayOfMonth(1), now.withDayOfMonth(now.lengthOfMonth()), true),
                Arguments.of("Tập thể phòng ban + UNIVERSAL_ALL giữ nguyên UNIVERSAL_ALL",
                        """
                        {"seedType":"NAMED_DEPARTMENT","seedName":"Phòng Kỹ thuật","quantifier":"UNIVERSAL_ALL",
                         "relationConditions":[{"fromType":"DEPARTMENT","operator":"IN","relation":"MEMBERS","toType":"USER"}],
                         "conditionTree":{"kind":"PREDICATE","attribute":"CHECKIN_STATUS","operator":"EQ","targetValue":"CHECKED_IN","timeWindow":{"unit":"DAY","offset":0}},
                         "projections":[{"attribute":"USER_FULL_NAME","queryOp":"LIST"}]}
                        """,
                        QuantifierType.UNIVERSAL_ALL, null, null, false)
        );
    }

    @ParameterizedTest(name = "[NLU Matrix] {0}")
    @MethodSource("timeWindowAndQuantifierScenarios")
    @DisplayName("Ma trận NLU: TimeWindow 1 base & chuẩn hóa Quantifier")
    void evaluatesTimeWindowAndQuantifierMatrix(
            String label,
            String json,
            QuantifierType expectedQuantifier,
            LocalDate expectedStart,
            LocalDate expectedEnd,
            boolean expectedRange
    ) {
        StructuredQueryPlan plan = decoder.decode(json, label);
        assertNotNull(plan, "Plan null cho scenario: " + label);
        assertEquals(expectedQuantifier, plan.quantifier(), "Sai quantifier ở: " + label);

        TimeWindow tw = plan.projections().get(0).timeWindow();
        if (expectedStart != null) {
            assertNotNull(tw, "Thiếu TimeWindow ở: " + label);
            assertEquals(expectedStart, tw.startDate(), "Sai startDate ở: " + label);
            assertEquals(expectedEnd, tw.endDate(), "Sai endDate ở: " + label);
            assertEquals(expectedRange, tw.isRange(), "Sai isRange ở: " + label);
        }
    }

    // ==================== 2. MA TRẬN VERIFY DỮ LIỆU THẬT VS GIẢ ĐỊNH ====================

    static Stream<Arguments> verifyExecutionScenarios() {
        return Stream.of(
                Arguments.of("BASE_SALARY=null, claim=20tr, UNIVERSAL_ALL -> báo chưa có dữ liệu",
                        AttributeKey.BASE_SALARY, null, 20_000_000L, QuantifierType.UNIVERSAL_ALL, "chưa có dữ liệu", "Đúng vậy"),
                Arguments.of("BASE_SALARY=null, claim=15tr, EXISTS_ANY -> báo chưa có dữ liệu",
                        AttributeKey.BASE_SALARY, null, 15_000_000L, QuantifierType.EXISTS_ANY, "chưa có dữ liệu", "Đúng vậy"),
                Arguments.of("BASE_SALARY=15tr, claim=20tr, UNIVERSAL_ALL -> đính chính 15.000.000",
                        AttributeKey.BASE_SALARY, new BigDecimal("15000000"), 20_000_000L, QuantifierType.UNIVERSAL_ALL, "15.000.000", "Đúng vậy"),
                Arguments.of("BASE_SALARY=15tr, claim=10tr, INDIVIDUAL_LIST -> đính chính 15.000.000",
                        AttributeKey.BASE_SALARY, new BigDecimal("15000000"), 10_000_000L, QuantifierType.INDIVIDUAL_LIST, "15.000.000", "Chính xác"),
                Arguments.of("BASE_SALARY=15tr, claim=15tr, INDIVIDUAL_LIST -> xác nhận Chính xác",
                        AttributeKey.BASE_SALARY, new BigDecimal("15000000"), 15_000_000L, QuantifierType.INDIVIDUAL_LIST, "Chính xác", "chưa chính xác"),
                Arguments.of("LEAVE_BALANCE=12, claim=5 -> đính chính 12",
                        AttributeKey.LEAVE_BALANCE, 12, 5, QuantifierType.UNIVERSAL_ALL, "12", "Chính xác"),
                Arguments.of("MONTHLY_LATE_COUNT=2, claim=2 -> xác nhận Chính xác",
                        AttributeKey.MONTHLY_LATE_COUNT, 2, 2, QuantifierType.INDIVIDUAL_LIST, "Chính xác", "chưa chính xác"),
                Arguments.of("MONTHLY_LATE_COUNT=null, claim=0 -> báo chưa có dữ liệu",
                        AttributeKey.MONTHLY_LATE_COUNT, null, 0, QuantifierType.UNIVERSAL_ALL, "chưa có dữ liệu", "Đúng vậy")
        );
    }

    @ParameterizedTest(name = "[Verify Matrix] {0}")
    @MethodSource("verifyExecutionScenarios")
    @DisplayName("Ma trận Execute VERIFY: không bao giờ xác nhận sai khi null hoặc lệch dữ liệu")
    void evaluatesVerifyScenariosAcrossAttributesAndQuantifiers(
            String label,
            AttributeKey attribute,
            Object actualDbValue,
            Object claimedValue,
            QuantifierType incomingQuantifier,
            String mustContain,
            String mustNotContain
    ) {
        var selfRef = new EntityRef(currentUser.getId(), EntityType.USER, currentUser.getFullName());
        var plan = new StructuredQueryPlan(
                label,
                new SubjectPipeline(SeedSpec.self(), List.of()),
                null,
                List.of(new ProjectionClause(attribute, QueryOp.VERIFY, claimedValue, null, 1)),
                incomingQuantifier,
                null
        );
        when(compiler.compile(eq(label), eq(currentUser))).thenReturn(plan);
        when(resolver.resolve(any(), eq(currentUser))).thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                plan.subjectPipeline(), Set.of(selfRef), Set.of(), Set.of(currentUser.getId()), "1 người"
        ));
        when(dataProvider.getAttributeValue(eq(currentUser.getId()), eq(attribute), any())).thenReturn(actualDbValue);

        var result = executor.execute(label, currentUser);
        assertEquals(QueryPlanExecutor.ResolutionStatus.ANSWER, result.status());
        assertTrue(result.renderedAnswer().contains(mustContain),
                "Expected '" + mustContain + "' in: " + result.renderedAnswer());
        assertFalse(result.renderedAnswer().contains(mustNotContain),
                "Did not expect '" + mustNotContain + "' in: " + result.renderedAnswer());
    }

    // ==================== 3. ĐỒNG NHẤT 100% NỘI DUNG ONLINE VS OFFLINE & TRỤC DỌC THỰC THỂ ====================

    static Stream<Arguments> onlineOfflineParityScenarios() {
        return Stream.of(
                Arguments.of("nay tôi đi muộn, có bị phạt 200k không ?",
                        "Hôm nay bạn không có ca làm việc.",
                        "Đi muộn quá 15 phút phạt 150.000 VNĐ"),
                Arguments.of("lương cơ bản của tôi là 30 triệu đúng không?",
                        "Chưa có dữ liệu lương cơ bản hợp đồng trên hệ thống.",
                        "Phụ cấp ăn trưa 730.000 VNĐ")
        );
    }

    @ParameterizedTest(name = "[Online vs Offline Parity] {0}")
    @MethodSource("onlineOfflineParityScenarios")
    @DisplayName("Đồng nhất 100% nội dung: Online Tool Calling và Offline Core fill cùng CanonicalTurnBundle")
    void evaluatesOnlineVsOfflineCanonicalContentParity(String userQuery, String engineTruth, String ragChunkContent) {
        Policy policy = Policy.builder()
                .id(1L)
                .title("Quy chế nội bộ")
                .visibility(PolicyVisibility.PUBLIC)
                .effectiveFrom(LocalDate.of(2026, 11, 5))
                .isActive(true)
                .build();
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(policy));
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(policy));

        var mockedExecutor = mock(QueryPlanExecutor.class);
        when(mockedExecutor.execute(anyString(), eq(currentUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(
                        null, Set.of(currentUser.getId()), Set.of(currentUser.getId()), Set.of(), engineTruth));
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(new PolicyEmbeddingService.ScoredChunk(
                        10L, 1L, "Điều 4", "Quy định áp dụng", ragChunkContent, 0.92)));

        // 1. Chế độ OFFLINE: gọi thẳng executeCanonicalOfflineTurn
        AuthenticatedUserService offlineAuth = mock(AuthenticatedUserService.class);
        when(offlineAuth.getCurrentUser()).thenReturn(currentUser);
        var offlineService = new PolicyChatService(
                embeddingService, null, policyRepository,
                offlineAuth, mockedExecutor);
        CanonicalTurnBundle offlineBundle = offlineService.executeCanonicalOfflineTurn(
                userQuery, currentUser, Set.of(1L), "Liên hệ HR");
        assertTrue(offlineBundle.hasDataOrPolicyOrAction());
        assertTrue(offlineBundle.databaseFactBlocks().contains(engineTruth));
        assertTrue(offlineBundle.canonicalReply().contains(engineTruth));
        assertTrue(offlineBundle.canonicalReply().contains(ragChunkContent));
        assertEquals(1, offlineBundle.sources().size());

        // 2. Chế độ ONLINE (Tool Calling): dùng chính StructuredQueryTool & PolicySearchTool trên cùng Core
        var qTool = new com.attendance.module.chatbot.engine.tool.StructuredQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(qTool, "queryPlanExecutor", mockedExecutor);
        var pTool = new com.attendance.module.chatbot.engine.tool.PolicySearchTool();
        ReflectionTestUtils.setField(pTool, "embeddingService", embeddingService);
        ReflectionTestUtils.setField(pTool, "policyRepository", policyRepository);

        var toolCtx = new com.attendance.module.chatbot.engine.tool.ToolExecutionContext(
                currentUser, LocalDate.now(), Set.of(1L), "Liên hệ HR");
        String qToolOut = qTool.execute(toolCtx, java.util.Map.of("question", userQuery));
        String pToolOut = pTool.execute(toolCtx, java.util.Map.of("query", userQuery));
        CanonicalTurnBundle onlineBundle = toolCtx.toCanonicalTurnBundle();

        // 3. Khẳng định 100% nội dung fill lên giữa Online và Offline TRÙNG KHỚP TUYỆT ĐỐI
        assertEquals(offlineBundle.databaseFactBlocks(), onlineBundle.databaseFactBlocks());
        assertEquals(offlineBundle.policyChunkBlocks(), onlineBundle.policyChunkBlocks());
        assertEquals(offlineBundle.canonicalReply(), onlineBundle.canonicalReply());
        assertEquals(offlineBundle.sources().size(), onlineBundle.sources().size());
        assertEquals(offlineBundle.sources().get(0).getPolicyTitle(), onlineBundle.sources().get(0).getPolicyTitle());
        assertEquals(engineTruth, qToolOut);
        assertTrue(pToolOut.contains(ragChunkContent));
    }

    @org.junit.jupiter.api.Test
    @DisplayName("Trục dọc Thực thể: EntityType.DEPARTMENT mở rộng name/code/description/manager/branch/memberCount & chuẩn hóa alias")
    void evaluatesVerticalEntityAttributeNormalization() {
        assertEquals(Optional.of(AttributeKey.DEPARTMENT_DESCRIPTION),
                AttributeKey.fromLegacyOrVertical("DEPARTMENT.description"));
        assertEquals(Optional.of(AttributeKey.DEPARTMENT_DESCRIPTION),
                AttributeKey.fromLegacyOrVertical("DEPARTMENT", "description"));
        assertEquals(Optional.of(AttributeKey.DEPARTMENT_DESCRIPTION),
                AttributeKey.fromLegacyOrVertical("DEPARTMENT_DESCRIPTION"));
        assertEquals(Optional.of(AttributeKey.CHECKIN_STATUS),
                AttributeKey.fromLegacyOrVertical("TODAY_CHECKIN_STATUS"));
        assertEquals(Optional.of(AttributeKey.WORKING_DAYS),
                AttributeKey.fromLegacyOrVertical("MONTHLY_WORKING_DAYS"));
        assertEquals(Optional.of(AttributeKey.LATE_COUNT),
                AttributeKey.fromLegacyOrVertical("MONTHLY_LATE_COUNT"));

        List<AttributeKey> deptAspects = AttributeKey.aspectsOf(EntityType.DEPARTMENT);
        assertTrue(deptAspects.containsAll(List.of(
                AttributeKey.DEPARTMENT_NAME,
                AttributeKey.DEPARTMENT_CODE,
                AttributeKey.DEPARTMENT_DESCRIPTION,
                AttributeKey.DEPARTMENT_MANAGER,
                AttributeKey.DEPARTMENT_BRANCH,
                AttributeKey.DEPARTMENT_MEMBER_COUNT
        )));
    }

    // ==================== 4. KỊCH BẢN HỘI THOẠI ĐA LƯỢT THỰC TẾ (MULTI-TURN SCENARIOS) ====================

    @org.junit.jupiter.api.Test
    @DisplayName("Kịch bản 1: Đòi đơn chưa hỗ trợ -> xin nghỉ phép -> cung cấp startDate -> hỏi xen kẽ quy chế -> cung cấp endDate -> xác nhận")
    void multiTurnScenarioUnsupportedThenLeaveWithInterruptionAndConfirm() {
        var nluClient = mock(com.attendance.module.chatbot.service.client.GeminiChatClient.class);
        when(nluClient.isAvailable()).thenReturn(true);

        var leaveContract = new com.attendance.module.chatbot.engine.action.contract.LeaveRequestContract();
        var shiftContract = new com.attendance.module.chatbot.engine.action.contract.ShiftChangeRequestContract();
        var registry = new com.attendance.module.chatbot.engine.action.ActionRegistry(List.of(leaveContract, shiftContract));
        var memory = new ConversationEntityMemory();

        var nluService = new GenericActionNluService(registry, new ObjectMapper());
        ReflectionTestUtils.setField(nluService, "chatClient", nluClient);

        var orchestrator = new GenericActionOrchestrator(registry, nluService);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", memory);
        ReflectionTestUtils.setField(orchestrator, "chatClient", nluClient);

        // Turn 1: Đòi đơn chưa hỗ trợ -> phải báo chưa hỗ trợ & giữ session ở IDLE
        when(nluClient.generateResponse(anyString(), contains("đăng ký lịch làm")))
                .thenReturn("{\"turnIntent\":\"UNSUPPORTED_ACTION\",\"actionType\":null,\"extractedSlots\":{},\"unsupportedReason\":\"raw\"}");
        var turn1 = orchestrator.orchestrate("tạo cho tôi đơn đăng ký lịch làm của tuần tới", currentUser, null);
        assertTrue(turn1.isPresent());
        assertTrue(turn1.get().getReply().contains("Hiện tại hệ thống chưa hỗ trợ"));
        assertFalse(turn1.get().getReply().contains("raw"));
        assertEquals(com.attendance.module.chatbot.engine.context.DialogueState.IDLE,
                memory.getOrCreateDialogueSession(currentUser.getId()).getState());

        // Turn 2: Chuyển sang đơn xin nghỉ phép (chưa có ngày -> hỏi startDate)
        when(nluClient.generateResponse(anyString(), contains("xin nghỉ phép")))
                .thenReturn("{\"turnIntent\":\"START_OR_CONTINUE_ACTION\",\"actionType\":\"CREATE_LEAVE_REQUEST\",\"extractedSlots\":{}}");
        var turn2 = orchestrator.orchestrate("vậy tạo giúp tôi đơn xin nghỉ phép", currentUser, null);
        assertTrue(turn2.isPresent());
        assertTrue(turn2.get().getReply().contains("Ngày bắt đầu nghỉ"));
        assertEquals(com.attendance.module.chatbot.engine.context.DialogueState.COLLECTING_SLOTS,
                memory.getOrCreateDialogueSession(currentUser.getId()).getState());

        // Turn 3: User chỉ cung cấp ngày bắt đầu -> lưu startDate, vẫn giữ COLLECTING_SLOTS và hỏi tiếp endDate
        String nextDay = LocalDate.now().plusDays(1).toString();
        when(nluClient.generateResponse(anyString(), contains("từ ngày mai")))
                .thenReturn("{\"turnIntent\":\"START_OR_CONTINUE_ACTION\",\"actionType\":\"CREATE_LEAVE_REQUEST\",\"extractedSlots\":{\"startDate\":\""
                        + nextDay + "\"}}");
        var turn3 = orchestrator.orchestrate("từ ngày mai", currentUser, null);
        assertTrue(turn3.isPresent());
        assertTrue(turn3.get().getReply().contains("Ngày kết thúc nghỉ"));
        assertEquals(com.attendance.module.chatbot.engine.context.DialogueState.COLLECTING_SLOTS,
                memory.getOrCreateDialogueSession(currentUser.getId()).getState());
        assertEquals(nextDay, memory.getOrCreateDialogueSession(currentUser.getId()).getCollectedSlots().get("startDate"));

        // Turn 4: Hỏi xen kẽ quy chế -> nhường về RAG (Optional.empty), NHƯNG không làm mất phiên & startDate đã điền ở Turn 3
        var turn4 = orchestrator.orchestrate("quy định nghỉ phép năm bao nhiêu ngày thế nào?", currentUser, null);
        assertTrue(turn4.isEmpty(), "Câu hỏi quy chế phải nhường về luồng RAG");
        var sessionAfterInterrupt = memory.getOrCreateDialogueSession(currentUser.getId());
        assertEquals(com.attendance.module.chatbot.engine.context.DialogueState.COLLECTING_SLOTS,
                sessionAfterInterrupt.getState());
        assertEquals(ActionType.CREATE_LEAVE_REQUEST, sessionAfterInterrupt.getActiveActionType());
        assertEquals(nextDay, sessionAfterInterrupt.getCollectedSlots().get("startDate"));

        // Turn 5: User cung cấp tiếp ngày kết thúc -> ghép với startDate từ Turn 3 để dựng Draft READY_TO_SUBMIT
        String dayAfter = LocalDate.now().plusDays(2).toString();
        when(nluClient.generateResponse(anyString(), contains("đến hết ngày kia")))
                .thenReturn("{\"turnIntent\":\"START_OR_CONTINUE_ACTION\",\"actionType\":\"CREATE_LEAVE_REQUEST\",\"extractedSlots\":{\"endDate\":\""
                        + dayAfter + "\"}}");
        var turn5 = orchestrator.orchestrate("đến hết ngày kia", currentUser, null);
        assertTrue(turn5.isPresent());
        assertNotNull(turn5.get().getActionDraft());
        assertEquals("READY_TO_SUBMIT", turn5.get().getActionDraft().getStatus());
        assertEquals(nextDay, turn5.get().getActionDraft().getPayload().get("startDate"));
        assertEquals(dayAfter, turn5.get().getActionDraft().getPayload().get("endDate"));
        assertEquals(com.attendance.module.chatbot.engine.context.DialogueState.DRAFT_PROPOSED,
                memory.getOrCreateDialogueSession(currentUser.getId()).getState());

        // Turn 6: Xác nhận gửi đơn (fast-path CONSENT_PATTERN trong DRAFT_PROPOSED)
        var turn6 = orchestrator.orchestrate("ok tạo đi", currentUser, null);
        assertTrue(turn6.isPresent());
        assertNotNull(turn6.get().getActionDraft());
        assertEquals("READY_TO_SUBMIT", turn6.get().getActionDraft().getStatus());
    }

    @org.junit.jupiter.api.Test
    @DisplayName("Kịch bản 2: Tool Calling đa lượt - Hỏi tiền đề sai -> Kiểm chứng lương 20tr -> Xin nghỉ phép cung cấp từng slot qua Turn 3 & 4")
    void multiTurnScenarioToolCallingFalsePremiseThenSalaryVerifyThenAction() {
        var memory = new ConversationEntityMemory();
        var scopeService = mock(DataScopeService.class);
        var qExec = mock(QueryPlanExecutor.class);
        var embSvc = mock(PolicyEmbeddingService.class);
        var polRepo = mock(PolicyRepository.class);
        var llm = mock(com.attendance.module.chatbot.service.client.ChatModelClient.class);
        var actOrch = mock(GenericActionOrchestrator.class);
        when(llm.isAvailable()).thenReturn(true);

        var leaveContract = new com.attendance.module.chatbot.engine.action.contract.LeaveRequestContract();
        var reg = new com.attendance.module.chatbot.engine.action.ActionRegistry(List.of(leaveContract));

        var qTool = new com.attendance.module.chatbot.engine.tool.StructuredQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(qTool, "queryPlanExecutor", qExec);
        var pTool = new com.attendance.module.chatbot.engine.tool.PolicySearchTool();
        ReflectionTestUtils.setField(pTool, "embeddingService", embSvc);
        ReflectionTestUtils.setField(pTool, "policyRepository", polRepo);
        var aTool = new com.attendance.module.chatbot.engine.tool.ActionManagementTool();
        ReflectionTestUtils.setField(aTool, "actionRegistry", reg);
        ReflectionTestUtils.setField(aTool, "dataScopeService", scopeService);
        ReflectionTestUtils.setField(aTool, "actionOrchestrator", actOrch);

        var tRegistry = new com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry(List.of(qTool, pTool, aTool));
        var agent = new UnifiedAgentOrchestrator(tRegistry);
        agent.setOverrideChatClient(llm);
        ReflectionTestUtils.setField(agent, "conversationEntityMemory", memory);

        // Turn 1: "nay tôi đi muộn, có bị phạt 200k không?" -> gọi song song Query + Policy
        when(qExec.execute(contains("hôm nay"), eq(currentUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(null, Set.of(1L), Set.of(1L), Set.of(),
                        "Hôm nay bạn không có ca làm việc."));
        when(polRepo.findAllById(anySet())).thenReturn(List.of(
                Policy.builder().id(1L).title("Quy chế mới").effectiveFrom(LocalDate.of(2026, 11, 5)).build()));
        when(embSvc.searchRelevantChunks(eq("phạt đi muộn"), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(new PolicyEmbeddingService.ScoredChunk(1L, 1L, "Đ4", "Vi phạm", "Quá 15p phạt 150.000 VNĐ", 0.9)));
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(null, List.of(
                        new com.attendance.module.chatbot.service.client.ToolCall("t1", "execute_structured_query", Map.of("question", "lịch hôm nay")),
                        new com.attendance.module.chatbot.service.client.ToolCall("t2", "search_policy", Map.of("query", "phạt đi muộn"))
                )))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(
                        "Hôm nay bạn nghỉ nên không bị phạt. Mức phạt đúng là 150.000 VNĐ, không phải 200k.", List.of()));

        List<ChatTurnItem> turns = new ArrayList<>();

        var res1 = agent.runLoop("nay tôi đi muộn, có bị phạt 200k không?", currentUser, Set.of(1L), null);
        assertTrue(res1.isPresent());
        assertTrue(res1.get().getReply().contains("150.000 VNĐ"));
        assertEquals(1, res1.get().getSources().size());
        turns.add(new ChatTurnItem("nay tôi đi muộn, có bị phạt 200k không?", res1.get().getReply(), java.time.Instant.now()));
        memory.setRecentTurns(currentUser.getId(), turns);

        // Turn 2: "lương cơ bản của tôi có phải 20 triệu không?" -> lịch sử Turn 1 phải được giữ sang Turn 2
        when(qExec.execute(contains("lương cơ bản"), eq(currentUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(null, Set.of(1L), Set.of(1L), Set.of(),
                        "Hiện tại chưa có dữ liệu lương cơ bản hợp đồng để đối chiếu với 20.000.000 VNĐ."));
        reset(llm);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(null, List.of(
                        new com.attendance.module.chatbot.service.client.ToolCall("t3", "execute_structured_query", Map.of("question", "lương cơ bản 20 triệu"))
                )))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(
                        "Hệ thống chưa có dữ liệu lương cơ bản của bạn nên chưa thể xác nhận mức 20 triệu.", List.of()));

        var res2 = agent.runLoop("lương cơ bản của tôi có phải 20 triệu không?", currentUser, Set.of(1L), null);
        assertTrue(res2.isPresent());
        assertTrue(res2.get().getReply().contains("chưa có dữ liệu lương cơ bản"));
        turns.add(new ChatTurnItem("lương cơ bản của tôi có phải 20 triệu không?", res2.get().getReply(), java.time.Instant.now()));
        memory.setRecentTurns(currentUser.getId(), turns);

        // Turn 3: User xin nghỉ phép nhưng chỉ mới nêu ngày bắt đầu -> manage_action hỏi tiếp ngày kết thúc
        String nextDay = LocalDate.now().plusDays(1).toString();
        when(actOrch.orchestrate(contains("bắt đầu từ ngày mai"), eq(currentUser), any()))
                .thenReturn(Optional.of(ChatResponse.builder()
                        .reply("Bạn dự kiến nghỉ đến ngày nào?")
                        .build()));
        reset(llm);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(null, List.of(
                        new com.attendance.module.chatbot.service.client.ToolCall("t4", "manage_action",
                                Map.of("actionCode", "CREATE_LEAVE_REQUEST", "userUtterance", "tạo đơn xin nghỉ phép bắt đầu từ ngày mai"))
                )))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(
                        "Mình đã ghi nhận ngày bắt đầu là " + nextDay + ". Bạn dự kiến nghỉ đến ngày nào?", List.of()));

        var res3 = agent.runLoop("tạo đơn xin nghỉ phép bắt đầu từ ngày mai", currentUser, Set.of(1L), null);
        assertTrue(res3.isPresent());
        assertNull(res3.get().getActionDraft());
        assertTrue(res3.get().getReply().contains("đến ngày nào"));
        turns.add(new ChatTurnItem("tạo đơn xin nghỉ phép bắt đầu từ ngày mai", res3.get().getReply(), java.time.Instant.now()));
        memory.setRecentTurns(currentUser.getId(), turns);

        // Turn 4: User cung cấp tiếp ngày kết thúc ở lượt riêng -> manage_action dựng Draft READY_TO_SUBMIT
        var readyDraft = ChatResponse.ActionDraft.builder()
                .actionType("CREATE_LEAVE_REQUEST")
                .status("READY_TO_SUBMIT")
                .payload(Map.of("startDate", nextDay, "endDate", nextDay))
                .build();
        when(actOrch.orchestrate(contains("đến hết ngày mai"), eq(currentUser), any()))
                .thenReturn(Optional.of(ChatResponse.builder()
                        .reply("Đã chuẩn bị nháp đơn xin nghỉ phép.")
                        .actionDraft(readyDraft)
                        .build()));
        reset(llm);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(null, List.of(
                        new com.attendance.module.chatbot.service.client.ToolCall("t5", "manage_action",
                                Map.of("actionCode", "CREATE_LEAVE_REQUEST", "userUtterance", "đến hết ngày mai"))
                )))
                .thenReturn(new com.attendance.module.chatbot.service.client.ModelTurnResult(
                        "Mình đã dựng xong nháp đơn nghỉ phép ngày " + nextDay + ", bạn kiểm tra và xác nhận nhé.", List.of()));

        var res4 = agent.runLoop("đến hết ngày mai", currentUser, Set.of(1L), null);
        assertTrue(res4.isPresent());
        assertNotNull(res4.get().getActionDraft());
        assertEquals("READY_TO_SUBMIT", res4.get().getActionDraft().getStatus());

        var msgCaptor = ArgumentCaptor.forClass(List.class);
        verify(llm, atLeastOnce()).generateWithTools(anyString(), msgCaptor.capture(), anyList());
        @SuppressWarnings("unchecked")
        List<com.attendance.module.chatbot.service.client.AgentMessage> sentMsgs = msgCaptor.getValue();
        assertTrue(sentMsgs.stream().anyMatch(m -> m.text() != null && m.text().contains("200k")),
                "Turn 4 vẫn phải kế thừa được lịch sử từ Turn 1");
    }

    @org.junit.jupiter.api.Test
    @DisplayName("6. StructuredQueryPlanDecoder giải mã trục dọc ENTITY.aspect, {entity, aspect} và ẩn alias cũ khỏi prompt")
    void decodesVerticalAttributePathsAndHidesDeprecatedAliasesFromPrompt() {
        StructuredQueryPlan verticalDotPlan = decoder.decode("""
                {"seedType":"SELF","quantifier":"INDIVIDUAL_LIST","relationConditions":[],"conditionTree":null,
                 "projections":[
                   {"attribute":"DEPARTMENT.description","queryOp":"ASK"},
                   {"entity":"BRANCH","aspect":"address","queryOp":"ASK"},
                   {"attribute":"TODAY_CHECKIN_STATUS","queryOp":"ASK"}
                 ]}
                """, "chức năng phòng ban và địa chỉ chi nhánh");

        assertNotNull(verticalDotPlan);
        assertEquals(3, verticalDotPlan.projections().size());
        assertEquals(AttributeKey.DEPARTMENT_DESCRIPTION, verticalDotPlan.projections().get(0).attribute());
        assertEquals(AttributeKey.BRANCH_ADDRESS, verticalDotPlan.projections().get(1).attribute());
        assertEquals(AttributeKey.CHECKIN_STATUS, verticalDotPlan.projections().get(2).attribute());

        String prompt = decoder.instruction();
        assertTrue(prompt.contains("DEPARTMENT.description"));
        assertFalse(prompt.contains("TODAY_CHECKIN_STATUS"), "Prompt không được quảng bá alias @Deprecated");
        assertFalse(prompt.contains("MONTHLY_WORKING_DAYS"), "Prompt không được quảng bá alias @Deprecated");
        assertFalse(prompt.contains("MONTHLY_LATE_COUNT"), "Prompt không được quảng bá alias @Deprecated");
    }

    @org.junit.jupiter.api.Test
    @DisplayName("Kịch bản thực tế 4 lượt (Full Real Engine): Tạo đơn xin nghỉ -> ngày mai không có ca (nhắc Nguyễn Minh Anh) -> hỏi 'thông tin của người này' -> hỏi 'phòng này thuộc chi nhánh nào?'")
    void realEndToEndMultiTurnLeaveThenFollowUpEntitiesThroughFullEngine() {
        // Dựng dữ liệu nghiệp vụ thật (chỉ mock Repository trả về đúng bản ghi)
        var hqBranch = com.attendance.module.auth.model.Branch.builder()
                .id(5L).branchName("Trụ sở chính").address("123 Nguyễn Trãi, Hà Nội").isHeadquarters(true).build();
        var director = User.builder()
                .id(99L).fullName("Nguyễn Minh Anh").email("ceo@demo.local").jobTitle("Tổng Giám đốc")
                .branch(hqBranch).role("ROLE_DIRECTOR").build();
        var directorDept = Department.builder()
                .id(10L).departmentName("Ban Giám đốc").departmentCode("BGD")
                .description("Điều hành chiến lược toàn công ty").branch(hqBranch).manager(director).build();
        director.setDepartmentEntity(directorDept);
        var employee = User.builder()
                .id(1L).fullName("Trần Văn Nhân").email("nv@demo.local").jobTitle("Chuyên viên")
                .departmentEntity(directorDept).branch(hqBranch).role("ROLE_EMPLOYEE").build();

        var uRepo = mock(UserRepository.class);
        var dRepo = mock(DepartmentRepository.class);
        var bRepo = mock(BranchRepository.class);
        var scopeSvc = mock(DataScopeService.class);
        var authSvc = mock(AuthenticatedUserService.class);
        when(authSvc.getCurrentUser()).thenReturn(employee);
        when(uRepo.findAll()).thenReturn(List.of(employee, director));
        when(uRepo.findById(1L)).thenReturn(Optional.of(employee));
        when(uRepo.findById(99L)).thenReturn(Optional.of(director));
        when(dRepo.findAll()).thenReturn(List.of(directorDept));
        when(dRepo.findById(10L)).thenReturn(Optional.of(directorDept));
        when(bRepo.findAll()).thenReturn(List.of(hqBranch));
        when(bRepo.findById(5L)).thenReturn(Optional.of(hqBranch));

        // Dựng TOÀN BỘ ENGINE THẬT (không mock Compiler / Resolver / Executor / Orchestrator / SchemaRegistry / Memory)
        var memory = new ConversationEntityMemory();
        var schemaRegistry = new EntitySchemaRegistry(bRepo, dRepo, uRepo, scopeSvc);
        var realCompiler = new SemanticConditionCompiler(null, (GeminiChatClient) null, new ObjectMapper(), uRepo, dRepo, bRepo, memory);
        realCompiler.setEntitySchemaRegistry(schemaRegistry);
        var realResolver = new SubjectPipelineResolver(uRepo, dRepo, bRepo, scopeSvc, memory);
        var realAuthProvider = new com.attendance.module.chatbot.engine.evaluator.provider.AuthDomainAttributeProvider(uRepo, dRepo, bRepo);
        var realDataProvider = new AttributeDataProvider(List.of(realAuthProvider));
        var realEvaluator = new ConditionTreeEvaluator(realDataProvider, scopeSvc, realResolver);
        var realExecutor = new QueryPlanExecutor(realCompiler, realResolver, realEvaluator, realDataProvider, uRepo, scopeSvc, memory, schemaRegistry);

        var depEval = mock(com.attendance.module.chatbot.engine.action.ActionDependencyEvaluator.class);
        when(depEval.evaluateLeaveDependencies(eq(employee), any(), any(), anyString(), anyBoolean()))
                .thenReturn(com.attendance.module.chatbot.engine.action.ActionDependencyEvaluator.DependencyCheckReport.builder()
                        .isAllHoles(true)
                        .managerName("Nguyễn Minh Anh")
                        .managerEmail("ceo@demo.local")
                        .formattedAdvisoryText("Chào bạn, hệ thống kiểm tra thấy ngày mai bạn chưa có ca làm việc nào được phân công.\n\n"
                                + "Bạn không cần phải nộp đơn xin nghỉ.\n\n"
                                + "Nếu cần trao đổi thêm với quản lý, bạn có thể liên hệ trực tiếp Nguyễn Minh Anh (ceo@demo.local) tại Ban Giám đốc.")
                        .build());

        var leaveContract = new com.attendance.module.chatbot.engine.action.contract.LeaveRequestContract();
        ReflectionTestUtils.setField(leaveContract, "actionDependencyEvaluator", depEval);
        var actRegistry = new ActionRegistry(List.of(leaveContract));
        var actNlu = new GenericActionNluService(actRegistry, new ObjectMapper());
        var actOrchestrator = new GenericActionOrchestrator(actRegistry, actNlu);
        ReflectionTestUtils.setField(actOrchestrator, "conversationEntityMemory", memory);

        var realChatService = new PolicyChatService(null, (com.attendance.module.chatbot.service.client.ChatModelClient) null, null, authSvc, realExecutor);
        ReflectionTestUtils.setField(realChatService, "conversationEntityMemory", memory);
        ReflectionTestUtils.setField(realChatService, "genericActionOrchestrator", actOrchestrator);
        ReflectionTestUtils.setField(realChatService, "entitySchemaRegistry", schemaRegistry);

        // Turn 1: "tạo giúp tôi đơn xin nghỉ" -> Hỏi thiếu ngày bắt đầu/kết thúc
        var r1 = new ChatRequest();
        r1.setMessage("tạo giúp tôi đơn xin nghỉ");
        ChatResponse res1 = realChatService.chat(r1);
        assertFalse(res1.isFallback());
        assertTrue(res1.getReply().contains("Ngày bắt đầu nghỉ"), "Turn 1 phải hỏi ngày nghỉ: " + res1.getReply());

        // Turn 2: "nghỉ trong ngày mai thôi" -> Báo không có ca, nhắc tên Nguyễn Minh Anh & Ban Giám đốc -> tự động lưu vào Memory
        var r2 = new ChatRequest();
        r2.setMessage("nghỉ trong ngày mai thôi");
        ChatResponse res2 = realChatService.chat(r2);
        assertFalse(res2.isFallback());
        assertTrue(res2.getReply().contains("Nguyễn Minh Anh"), "Turn 2 phải nhắc quản lý: " + res2.getReply());

        // Turn 3: "vậy cho tôi xin thông tin của người này" -> Full Real Engine giải CONTEXT_USER = Nguyễn Minh Anh!
        var r3 = new ChatRequest();
        r3.setMessage("vậy cho tôi xin thông tin của người này");
        ChatResponse res3 = realChatService.chat(r3);
        assertFalse(res3.isFallback(), "Turn 3 không được rơi vào smart fallback: " + res3.getReply());
        assertTrue(res3.getReply().contains("Nguyễn Minh Anh"), "Turn 3 phải trả thông tin Nguyễn Minh Anh: " + res3.getReply());
        assertTrue(res3.getReply().contains("ceo@demo.local") || res3.getReply().contains("Tổng Giám đốc"),
                "Turn 3 phải có email/chức danh công vụ: " + res3.getReply());

        // Turn 4: "phòng này thuộc chi nhánh nào?" -> Full Real Engine giải CONTEXT_DEPARTMENT = Ban Giám đốc -> Trụ sở chính!
        var r4 = new ChatRequest();
        r4.setMessage("phòng này thuộc chi nhánh nào?");
        ChatResponse res4 = realChatService.chat(r4);
        assertFalse(res4.isFallback(), "Turn 4 không được rơi vào smart fallback: " + res4.getReply());
        assertTrue(res4.getReply().contains("Trụ sở chính"), "Turn 4 phải trả chi nhánh Trụ sở chính: " + res4.getReply());

        // Turn 5: Ngữ cảnh có 2 phòng ban nhập nhằng (Ban Giám đốc, Phòng Nhân sự) -> hỏi "phòng đó thuộc chi nhánh nào?" -> PHẢI hỏi lại CLARIFICATION!
        memory.recordMentionedEntities(employee.getId(), Map.of(
                EntityType.DEPARTMENT, List.of(
                        new EntityRef(10L, EntityType.DEPARTMENT, "Ban Giám đốc"),
                        new EntityRef(11L, EntityType.DEPARTMENT, "Phòng Nhân sự")
                )
        ));
        var r5 = new ChatRequest();
        r5.setMessage("phòng đó có trưởng phòng là ai?");
        ChatResponse res5 = realChatService.chat(r5);
        assertTrue(res5.getReply().contains("nhiều phòng ban")
                && res5.getReply().contains("Ban Giám đốc")
                && res5.getReply().contains("Phòng Nhân sự"),
                "Khi ngữ cảnh có nhiều phòng ban, phải hỏi lại CLARIFICATION kèm tên ứng viên: " + res5.getReply());
    }
}
