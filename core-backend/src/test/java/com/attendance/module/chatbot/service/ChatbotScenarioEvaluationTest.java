package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatRequest;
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
import com.attendance.module.chatbot.service.prompt.PromptContextAssembler;
import com.attendance.module.chatbot.service.prompt.contributor.ConversationStateContributor;
import com.attendance.module.chatbot.service.prompt.contributor.CoreEnvelopeContributor;
import com.attendance.module.chatbot.service.prompt.contributor.DomainSchemaCatalogContributor;
import com.attendance.module.chatbot.service.prompt.contributor.KnowledgeRagContributor;
import com.attendance.module.chatbot.service.prompt.contributor.RequesterScopeContributor;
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
import java.util.List;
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
        UserPersonalContextService personalContextService = mock(UserPersonalContextService.class);
        when(personalContextService.formatContextForPrompt(any())).thenReturn("");

        Policy defaultPolicy = Policy.builder()
                .id(1L)
                .title("Quy chế nội bộ")
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(defaultPolicy));
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(defaultPolicy));

        var leaveContract = mock(ActionContract.class);
        when(leaveContract.getActionType()).thenReturn(ActionType.CREATE_LEAVE_REQUEST);
        when(leaveContract.getTitle()).thenReturn("Đơn xin nghỉ phép");
        when(leaveContract.getDescription()).thenReturn("Tạo đơn xin nghỉ phép năm hoặc nghỉ ốm.");
        ActionRegistry actionRegistry = new ActionRegistry(List.of(leaveContract));

        PromptContextAssembler assembler = new PromptContextAssembler(List.of(
                new ConversationStateContributor(),
                new DomainSchemaCatalogContributor(actionRegistry),
                new RequesterScopeContributor(personalContextService),
                new CoreEnvelopeContributor(),
                new KnowledgeRagContributor()
        ));

        chatService = new PolicyChatService(
                embeddingService, chatClient, policyRepository, authenticatedUserService, personalContextService
        );
        ReflectionTestUtils.setField(chatService, "actionRegistry", actionRegistry);
        ReflectionTestUtils.setField(chatService, "promptContextAssembler", assembler);
        ReflectionTestUtils.setField(chatService, "queryPlanExecutor", executor);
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

    // ==================== 3. MA TRẬN TÁC VỤ CHƯA HỖ TRỢ & TIỀN ĐỀ SAI ====================

    static Stream<Arguments> unsupportedActionPrompts() {
        return Stream.of(
                Arguments.of("tạo cho tôi đơn đăng ký lịch làm tuần tới"),
                Arguments.of("lập đơn xin ứng lương tháng này giúp tôi"),
                Arguments.of("tạo đơn đăng ký làm thêm giờ cuối tuần"),
                Arguments.of("tạo cho tôi đơn đăng ký làm việc từ xa ngày mai"),
                Arguments.of("gửi đơn xin cấp laptop mới")
        );
    }

    @ParameterizedTest(name = "[Unsupported Action] {0}")
    @MethodSource("unsupportedActionPrompts")
    @DisplayName("Ma trận tác vụ chưa hỗ trợ: luôn kèm danh mục năng lực & cấm ép sang đơn khác")
    void evaluatesUnsupportedActionGuards(String userQuery) {
        reset(chatClient);
        when(chatClient.isAvailable()).thenReturn(true);
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble())).thenReturn(List.of());
        when(chatClient.generateResponse(anyString(), anyString())).thenReturn("Hệ thống chưa hỗ trợ loại đơn này.");

        var response = chatService.chat(ChatRequest.builder().message(userQuery).build());
        assertNotNull(response);
        assertFalse(response.isFallback());

        ArgumentCaptor<String> sysCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatClient).generateResponse(sysCaptor.capture(), promptCaptor.capture());

        assertTrue(sysCaptor.getValue().contains("chưa có trong danh mục, phải báo rõ hệ thống hiện chưa hỗ trợ"));
        assertTrue(promptCaptor.getValue().contains("NĂNG LỰC TÁC VỤ TRỢ LÝ HỖ TRỢ TRÊN HỆ THỐNG"));
        assertTrue(promptCaptor.getValue().contains("tuyệt đối không tự suy đoán hay ép sang loại đơn khác"));
    }

    static Stream<Arguments> falsePremiseCrossDomainPrompts() {
        return Stream.of(
                Arguments.of("nay tôi đi muộn, có bị phạt 200k không ?",
                        "Hôm nay bạn không có ca làm việc.", "Đi muộn quá 15 phút phạt 150.000 VNĐ"),
                Arguments.of("nếu đi muộn 10 phút thì có bị phạt 100k không?",
                        "Hôm nay bạn không có ca làm việc.", "Đi muộn trong 15 phút đầu không bị phạt"),
                Arguments.of("lương cơ bản của tôi là 30 triệu đúng không?",
                        "Chưa có dữ liệu lương cơ bản hợp đồng trên hệ thống.", "Phụ cấp ăn trưa 730.000 VNĐ")
        );
    }

    @ParameterizedTest(name = "[False Premise] {0}")
    @MethodSource("falsePremiseCrossDomainPrompts")
    @DisplayName("Ma trận tiền đề sai: Prompt luôn ghép đủ Engine Truth + RAG + nhãn đối chiếu chéo")
    void evaluatesFalsePremisePromptAssembly(String userQuery, String engineTruth, String ragChunkContent) {
        Policy policy = Policy.builder()
                .id(1L)
                .title("Quy chế nội bộ")
                .effectiveFrom(LocalDate.of(2026, 11, 5))
                .build();
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(policy));

        var queryExecution = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(currentUser.getId()), Set.of(currentUser.getId()), Set.of(), engineTruth
        );

        String ragContext = "--- [VĂN BẢN QUY CHẾ: \"Quy chế nội bộ\" | NGÀY ÁP DỤNG / HIỆU LỰC: 05/11/2026] ---\n"
                + ragChunkContent + "\n\n";

        String prompt = (String) ReflectionTestUtils.invokeMethod(
                chatService, "buildUnifiedPrompt",
                userQuery, null, queryExecution, ragContext, currentUser, null
        );
        String systemInstruction = (String) ReflectionTestUtils.invokeMethod(chatService, "getSystemInstruction");

        assertNotNull(prompt);
        assertTrue(prompt.contains("chỉ là một phần Ground Truth — vẫn phải đối chiếu thêm với Quy chế RAG"));
        assertTrue(prompt.contains(engineTruth));
        assertTrue(prompt.contains(ragChunkContent));
        assertNotNull(systemInstruction);
        assertTrue(systemInstruction.contains("Kiểm chứng & đính chính mọi thông tin sai trong câu hỏi"));
    }
}
