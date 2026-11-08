package com.attendance.module.chatbot.engine;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.evaluator.ConditionTreeEvaluator;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.security.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

class PropositionalLogicQueryPlanTest {

    private UserRepository userRepository;
    private DataScopeService dataScopeService;
    private AttributeDataProvider attributeDataProvider;
    private SubjectPipelineResolver resolver;
    private ConditionTreeEvaluator evaluator;
    private SemanticConditionCompiler compiler;
    private ConversationEntityMemory memory;
    private QueryPlanExecutor executor;

    private User currentUser;
    private User dev1;
    private User dev2;
    private User sales1;
    private Department deptIT;
    private Department deptSales;

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        dataScopeService = Mockito.mock(DataScopeService.class);
        attributeDataProvider = Mockito.mock(AttributeDataProvider.class);
        resolver = Mockito.mock(SubjectPipelineResolver.class);
        compiler = Mockito.mock(SemanticConditionCompiler.class);
        memory = new ConversationEntityMemory();

        evaluator = new ConditionTreeEvaluator(attributeDataProvider, dataScopeService, resolver);
        executor = new QueryPlanExecutor(compiler, resolver, evaluator, attributeDataProvider, userRepository, dataScopeService, memory);

        deptIT = Department.builder().id(10L).departmentName("Phòng Kỹ thuật").build();
        deptSales = Department.builder().id(20L).departmentName("Phòng Kinh doanh").build();

        currentUser = User.builder()
                .id(1L)
                .fullName("Trần Trưởng Phòng")
                .email("tp@congty.com")
                .departmentEntity(deptIT)
                .build();

        dev1 = User.builder()
                .id(101L)
                .fullName("Nguyễn Dev Một")
                .email("dev1@congty.com")
                .departmentEntity(deptIT)
                .build();

        dev2 = User.builder()
                .id(102L)
                .fullName("Lê Dev Hai")
                .email("dev2@congty.com")
                .departmentEntity(deptIT)
                .build();

        sales1 = User.builder()
                .id(201L)
                .fullName("Phạm Sales Một")
                .email("sales1@congty.com")
                .departmentEntity(deptSales)
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(userRepository.findById(101L)).thenReturn(Optional.of(dev1));
        when(userRepository.findById(102L)).thenReturn(Optional.of(dev2));
        when(userRepository.findById(201L)).thenReturn(Optional.of(sales1));

        when(dataScopeService.canAccessUser(anyLong(), anyString())).thenReturn(true);
    }

    @Test
    @DisplayName("UNIVERSAL_ALL (Tất cả đều thỏa mãn): Trả về xác nhận tất cả mọi người đã check-in")
    void testUniversalAll_everyoneMatches() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Tất cả nhân viên phòng kỹ thuật đã checkin chưa?",
                SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kỹ thuật"), RelationOp.MEMBERS),
                ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "ON_TIME"),
                List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS)),
                QuantifierType.UNIVERSAL_ALL
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.department(10L, "Phòng Kỹ thuật")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai")),
                        Set.of(101L, 102L),
                        "Thành viên Phòng Kỹ thuật"
                ));

        when(attributeDataProvider.evaluatePredicate(eq(101L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);
        when(attributeDataProvider.evaluatePredicate(eq(102L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);

        var result = executor.execute(plan, currentUser);

        assertEquals(Set.of(101L, 102L), result.candidateUserIds());
        assertEquals(Set.of(101L, 102L), result.matchingUserIds());
        assertTrue(result.renderedAnswer().contains("Đúng vậy, **tất cả** nhân sự trong nhóm (2 người) đều thỏa mãn"));
        assertTrue(result.renderedAnswer().contains("Nguyễn Dev Một"));
        assertTrue(result.renderedAnswer().contains("Lê Dev Hai"));
    }

    @Test
    @DisplayName("UNIVERSAL_ALL (Chưa đủ): Chỉ ra danh sách những người chưa check-in")
    void testUniversalAll_someNotMatching() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Tất cả nhân viên phòng kỹ thuật đã checkin chưa?",
                SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kỹ thuật"), RelationOp.MEMBERS),
                ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "ON_TIME"),
                List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS)),
                QuantifierType.UNIVERSAL_ALL
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.department(10L, "Phòng Kỹ thuật")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai")),
                        Set.of(101L, 102L),
                        "Thành viên Phòng Kỹ thuật"
                ));

        // 101L đã check-in, 102L chưa check-in
        when(attributeDataProvider.evaluatePredicate(eq(101L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);
        when(attributeDataProvider.evaluatePredicate(eq(102L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(false);

        var result = executor.execute(plan, currentUser);

        assertEquals(Set.of(101L, 102L), result.candidateUserIds());
        assertEquals(Set.of(101L), result.matchingUserIds());
        assertTrue(result.renderedAnswer().contains("Chưa đủ. Hiện tại có **1/2** nhân sự thỏa mãn điều kiện. Còn **1** nhân sự chưa thỏa mãn:"));
        assertTrue(result.renderedAnswer().contains("Lê Dev Hai"), "Phải nêu tên người chưa check-in");
    }

    @Test
    @DisplayName("EXISTS_ANY (Có ai không): Có người thỏa mãn điều kiện")
    void testExistsAny_someoneMatches() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Hôm nay có ai trong phòng kỹ thuật đi muộn không?",
                SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kỹ thuật"), RelationOp.MEMBERS),
                ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "LATE"),
                List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS)),
                QuantifierType.EXISTS_ANY
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.department(10L, "Phòng Kỹ thuật")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai")),
                        Set.of(101L, 102L),
                        "Thành viên Phòng Kỹ thuật"
                ));

        when(attributeDataProvider.evaluatePredicate(eq(101L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(false);
        when(attributeDataProvider.evaluatePredicate(eq(102L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);

        var result = executor.execute(plan, currentUser);

        assertTrue(result.renderedAnswer().contains("Có, hiện có **1** nhân sự thỏa mãn điều kiện:"));
        assertTrue(result.renderedAnswer().contains("Lê Dev Hai"));
    }

    @Test
    @DisplayName("EXISTS_ANY (Có ai không): Không có ai thỏa mãn điều kiện")
    void testExistsAny_noneMatches() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Hôm nay có ai trong phòng kỹ thuật đi muộn không?",
                SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kỹ thuật"), RelationOp.MEMBERS),
                ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "LATE"),
                List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS)),
                QuantifierType.EXISTS_ANY
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.department(10L, "Phòng Kỹ thuật")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai")),
                        Set.of(101L, 102L),
                        "Thành viên Phòng Kỹ thuật"
                ));

        when(attributeDataProvider.evaluatePredicate(anyLong(), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(false);

        var result = executor.execute(plan, currentUser);

        assertTrue(result.renderedAnswer().contains("Không có nhân sự nào trong nhóm thỏa mãn điều kiện."));
    }

    @Test
    @DisplayName("COUNT (Bao nhiêu người): Đếm số nhân sự thỏa mãn")
    void testCountQuantifier() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "Có bao nhiêu người trong phòng kỹ thuật đã chấm công?",
                SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kỹ thuật"), RelationOp.MEMBERS),
                ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "ON_TIME"),
                List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS)),
                QuantifierType.COUNT
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.department(10L, "Phòng Kỹ thuật")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai")),
                        Set.of(101L, 102L),
                        "Thành viên Phòng Kỹ thuật"
                ));

        when(attributeDataProvider.evaluatePredicate(eq(101L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);
        when(attributeDataProvider.evaluatePredicate(eq(102L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);

        var result = executor.execute(plan, currentUser);

        assertTrue(result.renderedAnswer().contains("Có tổng cộng **2** nhân sự thỏa mãn điều kiện."));
    }

    @Test
    @DisplayName("LOGIC MỆNH ĐỀ QUAN HỆ (OR - Hợp hai phòng ban): Lọc nhân sự thuộc Phòng IT HOẶC Phòng Kinh doanh")
    void testDisjunctionOfRelationPredicates() {
        SubjectPipeline itPipeline = SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kỹ thuật"), RelationOp.MEMBERS);
        SubjectPipeline salesPipeline = SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kinh doanh"), RelationOp.MEMBERS);

        when(resolver.resolve(eq(itPipeline), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        itPipeline, Set.of(), Set.of(), Set.of(101L, 102L), "Phòng Kỹ thuật"));

        when(resolver.resolve(eq(salesPipeline), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        salesPipeline, Set.of(), Set.of(), Set.of(201L), "Phòng Kinh doanh"));

        ConditionNode conditionTree = ConditionNode.LogicalGroupNode.or(
                ConditionNode.RelationPredicateNode.of(itPipeline),
                ConditionNode.RelationPredicateNode.of(salesPipeline)
        );

        Set<Long> candidates = Set.of(101L, 102L, 201L, 999L);
        var evalResult = evaluator.evaluate(conditionTree, candidates, currentUser);

        assertEquals(Set.of(101L, 102L, 201L), evalResult.matchingUserIds());
        assertFalse(evalResult.matchingUserIds().contains(999L));
    }

    @Test
    @DisplayName("LOGIC MỆNH ĐỀ GIAO THOA (AND): Thuộc Phòng IT VÀ Có tình trạng Đi muộn")
    void testConjunctionOfRelationAndAttribute() {
        SubjectPipeline itPipeline = SubjectPipeline.of(SeedSpec.namedDepartment("Phòng Kỹ thuật"), RelationOp.MEMBERS);

        when(resolver.resolve(eq(itPipeline), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        itPipeline, Set.of(), Set.of(), Set.of(101L, 102L), "Phòng Kỹ thuật"));

        ConditionNode conditionTree = ConditionNode.LogicalGroupNode.and(
                ConditionNode.RelationPredicateNode.of(itPipeline),
                ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "LATE")
        );

        // 101L đi đúng giờ, 102L đi muộn, 201L thuộc sales đi muộn
        when(attributeDataProvider.evaluatePredicate(eq(101L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(false);
        when(attributeDataProvider.evaluatePredicate(eq(102L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);
        when(attributeDataProvider.evaluatePredicate(eq(201L), eq(AttributeKey.TODAY_CHECKIN_STATUS), any(), any(), any())).thenReturn(true);

        Set<Long> candidates = Set.of(101L, 102L, 201L);
        var evalResult = evaluator.evaluate(conditionTree, candidates, currentUser);

        // Giao thoa: (IT) ∩ (LATE) = {101L, 102L} ∩ {102L, 201L} = {102L}
        assertEquals(Set.of(102L), evalResult.matchingUserIds());
    }

    @Test
    @DisplayName("COLD START CLARIFICATION (Hỏi đại từ ngữ cảnh ngay câu đầu tiên): Trả về câu hỏi làm rõ thân thiện")
    void testColdStartPronounClarification() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "họ đã check-in chưa?",
                SubjectPipeline.of(SeedSpec.contextUser()),
                ConditionNode.AtomicPredicateNode.eq(AttributeKey.TODAY_CHECKIN_STATUS, "ON_TIME"),
                List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS))
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(), Set.of(), Set.of(), Set.of(), "Ngữ cảnh"));

        // Memory chưa từng có lượt nào (Cold Start)
        memory.clearAll();

        var result = executor.execute(plan, currentUser);

        assertTrue(result.candidateUserIds().isEmpty());
        assertEquals(QueryPlanExecutor.ResolutionStatus.CLARIFICATION, result.status());
        assertTrue(result.renderedAnswer().contains("Hiện chưa có ngữ cảnh đối tượng hoặc phòng ban từ câu hỏi trước đó"));
        assertTrue(result.renderedAnswer().contains("Phòng Kỹ thuật"), "Gợi ý làm rõ thông minh dựa trên phòng ban của người hỏi");
    }

    @Test
    @DisplayName("EXPIRED CONTEXT (Ngữ cảnh quá 15 phút): Trả về thông báo hết hạn")
    void testExpiredContextClarification() {
        Instant t0 = Instant.parse("2026-11-07T08:00:00Z");
        Clock baseClock = Clock.fixed(t0, ZoneId.of("Asia/Ho_Chi_Minh"));
        memory.clearAll();
        memory.setClock(baseClock);

        // Ghi một lượt hợp lệ lúc t0
        memory.recordTurn(currentUser.getId(), List.of(EntityRef.user(101L, "Nguyễn Dev Một")), null, null, List.of());

        // Dịch thời gian thêm 15 phút 1 giây
        Clock expiredClock = Clock.offset(baseClock, Duration.ofSeconds(15 * 60 + 1));
        memory.setClock(expiredClock);

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "họ đã check-in chưa?",
                SubjectPipeline.of(SeedSpec.contextUser()),
                null,
                List.of(ProjectionClause.ask(AttributeKey.TODAY_CHECKIN_STATUS))
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(), Set.of(), Set.of(), Set.of(), "Ngữ cảnh"));

        var result = executor.execute(plan, currentUser);

        assertTrue(result.candidateUserIds().isEmpty());
        assertTrue(result.renderedAnswer().contains("Hiện chưa có ngữ cảnh đối tượng hoặc phòng ban từ câu hỏi trước đó (hoặc phiên hội thoại đã hết hạn)"));
    }

    @Test
    @DisplayName("CARDINALITY EXACT MATCH (Khớp đúng 2 người): '2 người này có chức vụ gì?' ánh xạ chức vụ từng người")
    void testExactCardinality_matchesContext_rendersBoth() {
        dev1.setJobTitle("Kỹ sư phần mềm");
        dev2.setJobTitle("Kiểm thử viên");
        when(userRepository.findById(101L)).thenReturn(Optional.of(dev1));
        when(userRepository.findById(102L)).thenReturn(Optional.of(dev2));
        when(attributeDataProvider.getAttributeValue(eq(101L), eq(AttributeKey.JOB_TITLE), any())).thenReturn("Kỹ sư phần mềm");
        when(attributeDataProvider.getAttributeValue(eq(102L), eq(AttributeKey.JOB_TITLE), any())).thenReturn("Kiểm thử viên");

        StructuredQueryPlan plan = new StructuredQueryPlan(
                "2 người này có chức vụ gì?",
                SubjectPipeline.of(SeedSpec.contextUser()),
                null,
                List.of(ProjectionClause.ask(AttributeKey.JOB_TITLE)),
                QuantifierType.INDIVIDUAL_LIST,
                2
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai")),
                        Set.of(101L, 102L),
                        "2 nhân sự từ ngữ cảnh"
                ));

        var result = executor.execute(plan, currentUser);

        assertEquals(Set.of(101L, 102L), result.candidateUserIds());
        assertEquals(QueryPlanExecutor.ResolutionStatus.ANSWER, result.status());
        assertTrue(result.renderedAnswer().contains("Nguyễn Dev Một"));
        assertTrue(result.renderedAnswer().contains("Kỹ sư phần mềm"));
        assertTrue(result.renderedAnswer().contains("Lê Dev Hai"));
        assertTrue(result.renderedAnswer().contains("Kiểm thử viên"));
    }

    @Test
    @DisplayName("CARDINALITY UNDER-SPECIFIED (Ngữ cảnh chỉ có 1 người mà hỏi 2 người): Hỏi làm rõ, không đoán mò")
    void testExactCardinality_underSpecified_asksClarification() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "2 người này có chức vụ gì?",
                SubjectPipeline.of(SeedSpec.contextUser()),
                null,
                List.of(ProjectionClause.ask(AttributeKey.JOB_TITLE)),
                QuantifierType.INDIVIDUAL_LIST,
                2
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một")),
                        Set.of(101L),
                        "1 nhân sự từ ngữ cảnh"
                ));

        var result = executor.execute(plan, currentUser);

        assertEquals(QueryPlanExecutor.ResolutionStatus.CLARIFICATION, result.status());
        assertTrue(result.renderedAnswer().contains("Trong ngữ cảnh câu hỏi trước chỉ có 1 nhân sự (Nguyễn Dev Một). Bạn muốn tra cứu thêm thông tin của nhân sự nào nữa?"));
    }

    @Test
    @DisplayName("CARDINALITY OVER-SPECIFIED (Ngữ cảnh có 3 người mà hỏi 2 người): Hỏi rõ chọn 2 người nào, không tự ý chọn 2 người gần nhất")
    void testExactCardinality_overSpecified_asksClarification() {
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "2 người này có chức vụ gì?",
                SubjectPipeline.of(SeedSpec.contextUser()),
                null,
                List.of(ProjectionClause.ask(AttributeKey.JOB_TITLE)),
                QuantifierType.INDIVIDUAL_LIST,
                2
        );

        when(resolver.resolve(eq(plan.subjectPipeline()), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai"), EntityRef.user(201L, "Phạm Sales Một")),
                        Set.of(EntityRef.user(101L, "Nguyễn Dev Một"), EntityRef.user(102L, "Lê Dev Hai"), EntityRef.user(201L, "Phạm Sales Một")),
                        Set.of(101L, 102L, 201L),
                        "3 nhân sự từ ngữ cảnh"
                ));

        var result = executor.execute(plan, currentUser);

        assertEquals(QueryPlanExecutor.ResolutionStatus.CLARIFICATION, result.status());
        assertTrue(result.renderedAnswer().contains("Danh sách ở câu hỏi trước có 3 nhân sự"));
        assertTrue(result.renderedAnswer().contains("Bạn muốn tra cứu thông tin của 2 nhân sự cụ thể nào?"));
    }

    @Test
    @DisplayName("TEMPORAL ROOT: Hỏi hôm qua phải trả về nhãn 'Hôm qua', không bị hardcode 'Hôm nay'")
    void testTemporalCheckin_yesterday_usesYesterdayLabel() {
        TimeWindow yesterdayWindow = TimeWindow.yesterday();
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "hôm qua tôi đã checkin chưa",
                SubjectPipeline.self(),
                null,
                List.of(ProjectionClause.ask(AttributeKey.CHECKIN_STATUS, yesterdayWindow)),
                QuantifierType.INDIVIDUAL_LIST
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(1L, "Trần Quản Lý")),
                        Set.of(EntityRef.user(1L, "Trần Quản Lý")),
                        Set.of(1L),
                        "Bản thân"
                ));

        when(attributeDataProvider.getAttributeValue(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(yesterdayWindow)))
                .thenReturn(com.attendance.enums.AttendanceStatus.ON_TIME);
        when(attributeDataProvider.getAttributeValue(eq(1L), eq(AttributeKey.CHECKIN_TIME), eq(yesterdayWindow)))
                .thenReturn(java.time.LocalTime.of(8, 25));

        var result = executor.execute(plan, currentUser);

        assertTrue(result.renderedAnswer().contains("Hôm qua ("), "Câu trả lời phải có nhãn Hôm qua");
        assertFalse(result.renderedAnswer().contains("Hôm nay ("), "Không được hardcode Hôm nay khi hỏi hôm qua");
        assertTrue(result.renderedAnswer().contains("08:25"));
    }

    @Test
    @DisplayName("TEMPORAL FUTURE: Hỏi ngày mai chưa diễn ra phải giải thích và gợi ý ca làm việc")
    void testTemporalCheckin_future_rendersShiftSuggestion() {
        TimeWindow tomorrowWindow = TimeWindow.tomorrow();
        StructuredQueryPlan plan = new StructuredQueryPlan(
                "ngày mai tôi đã checkin chưa",
                SubjectPipeline.self(),
                null,
                List.of(ProjectionClause.ask(AttributeKey.CHECKIN_STATUS, tomorrowWindow)),
                QuantifierType.INDIVIDUAL_LIST
        );

        when(resolver.resolve(any(), eq(currentUser)))
                .thenReturn(new SubjectPipelineResolver.PipelineResolutionResult(
                        plan.subjectPipeline(),
                        Set.of(EntityRef.user(1L, "Trần Quản Lý")),
                        Set.of(EntityRef.user(1L, "Trần Quản Lý")),
                        Set.of(1L),
                        "Bản thân"
                ));

        when(attributeDataProvider.getAttributeValue(eq(1L), eq(AttributeKey.ASSIGNED_SHIFT), eq(tomorrowWindow)))
                .thenReturn("Ca hành chính (08:00 - 17:30)");

        var result = executor.execute(plan, currentUser);

        assertTrue(result.renderedAnswer().contains("chưa diễn ra nên bạn chưa thể điểm danh"), "Phải nhận diện ngày mai chưa diễn ra");
        assertTrue(result.renderedAnswer().contains("Ca hành chính (08:00 - 17:30)"), "Phải gợi ý ca làm việc tương lai");
    }
}
