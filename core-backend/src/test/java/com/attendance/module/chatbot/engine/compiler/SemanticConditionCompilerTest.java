package com.attendance.module.chatbot.engine.compiler;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.security.*;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

class SemanticConditionCompilerTest {

    private UserRepository userRepository;
    private DepartmentRepository departmentRepository;
    private BranchRepository branchRepository;
    private SemanticConditionCompiler compiler;

    private User currentUser;

    @BeforeEach
    void setUp() {
        userRepository = Mockito.mock(UserRepository.class);
        departmentRepository = Mockito.mock(DepartmentRepository.class);
        branchRepository = Mockito.mock(BranchRepository.class);

        currentUser = User.builder()
                .id(1L)
                .fullName("Nguyễn Văn Tôi")
                .email("toi@congty.com")
                .build();

        compiler = new SemanticConditionCompiler(
                null, // will fallback to MockEmbeddingClient
                null, // no gemini client
                new ObjectMapper(),
                userRepository,
                departmentRepository,
                branchRepository
        );
    }

    @Test
    @DisplayName("COMPILER: Câu hỏi bản thân -> Seed là SELF")
    void shouldCompileSelfInquiry() {
        StructuredQueryPlan plan = compiler.compile("Hôm nay tôi đã chấm công chưa?", currentUser);

        assertNotNull(plan);
        assertEquals(SeedType.SELF, plan.subjectPipeline().seed().type());
    }

    @Test
    @DisplayName("LIVE TEST: Compiler phân tích câu 'hôm nay tôi chưa điểm danh phải không'")
    void testCompileTodayAttendanceVerification() {
        String query = "hôm nay tôi chưa điểm danh phải không";
        StructuredQueryPlan plan = compiler.compile(query, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[LOG TEST LIVE - SEMANTIC CONDITION COMPILER]");
        System.out.println("Query đầu vào: '" + query + "'");
        System.out.println("- SeedSpec: " + plan.subjectPipeline().seed());
        System.out.println("- PipelineSteps: " + plan.subjectPipeline().steps());
        System.out.println("- ConditionTree: " + plan.conditionTree());
        System.out.println("- Projections: " + plan.projections());
        System.out.println("========================================================\n");

        assertNotNull(plan);
        assertEquals(SeedType.SELF, plan.subjectPipeline().seed().type());
        assertNull(plan.conditionTree(), "Câu hỏi cá nhân VERIFY không được sinh conditionTree lọc");
    }

    @Test
    @DisplayName("LIVE TEST: Compiler phân biệt 'tôi muốn xin địa chỉ trụ sở chính' vs 'tôi muốn xin nghỉ phép'")
    void testCompileXinDiaChiVsXinNghiPhep() {
        Branch hq = Branch.builder().id(1L).branchName("Trụ sở chính").branchCode("HN_HQ").address("Tầng 5 Detech").build();
        when(branchRepository.findAll()).thenReturn(List.of(hq));

        String q1 = "tôi muốn xin địa chỉ trụ sở chính";
        StructuredQueryPlan plan1 = compiler.compile(q1, currentUser);

        String q2 = "tôi muốn xin nghỉ phép";
        StructuredQueryPlan plan2 = compiler.compile(q2, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[COMPILER LOG - SO SÁNH 2 CÂU]");
        System.out.println("CÂU 1: '" + q1 + "'");
        System.out.println("- SeedType: " + plan1.subjectPipeline().seed().type());
        System.out.println("- TargetName: " + plan1.subjectPipeline().seed().nameFilter());
        System.out.println("- ConditionTree: " + plan1.conditionTree());
        System.out.println("- Projections: " + plan1.projections());

        System.out.println("\nCÂU 2: '" + q2 + "'");
        System.out.println("- SeedType: " + plan2.subjectPipeline().seed().type());
        System.out.println("- ConditionTree: " + plan2.conditionTree());
        System.out.println("- Projections: " + plan2.projections());
        System.out.println("========================================================\n");

        assertEquals(SeedType.NAMED_BRANCH, plan1.subjectPipeline().seed().type());
        assertNull(plan1.conditionTree(), "Câu xin địa chỉ chi nhánh KHÔNG được sinh conditionTree");

        assertEquals(SeedType.SELF, plan2.subjectPipeline().seed().type());
        assertNull(plan2.conditionTree(), "Câu xin nghỉ phép cá nhân KHÔNG được sinh conditionTree lọc tập thể");
    }

    @Test
    @DisplayName("LIVE TEST: Biên dịch câu ghép hỏi nhiều vế đồng thời (Compound Query)")
    void testCompoundSentenceCompilation() {
        String query = "Cho tôi xem mức lương cơ bản và trạng thái chấm công hôm nay";
        StructuredQueryPlan plan = compiler.compile(query, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[COMPILER LOG - CÂU GHÉP ĐA MỆNH ĐỀ / MULTI-PROJECTION]");
        System.out.println("Query câu ghép: '" + query + "'");
        System.out.println("- SeedSpec: " + plan.subjectPipeline().seed());
        System.out.println("- Số lượng vế chiếu (Projections): " + plan.projections().size());
        for (int i = 0; i < plan.projections().size(); i++) {
            System.out.println("  + Vế " + (i + 1) + ": " + plan.projections().get(i).attribute() + " (Op: " + plan.projections().get(i).queryOp() + ")");
        }
        System.out.println("========================================================\n");

        assertNotNull(plan);
        assertTrue(plan.projections().size() >= 2, "Câu ghép phải bóc tách thành nhiều Projection Clauses");
    }

    @Test
    @DisplayName("LIVE TEST: Câu ghép có 2 SUBJECT khác nhau")
    void testCompoundSentenceWithTwoDifferentSubjects() {
        Department tech = Department.builder().id(2L).departmentName("Phòng Kỹ thuật").build();
        when(departmentRepository.findAll()).thenReturn(List.of(tech));

        Branch hq = Branch.builder().id(1L).branchName("Trụ sở chính").branchCode("HN_HQ").address("Tầng 5 Detech").build();
        when(branchRepository.findAll()).thenReturn(List.of(hq));

        String query = "Trụ sở chính ở đâu và phòng Kỹ thuật phụ trách mảng gì";
        StructuredQueryPlan plan = compiler.compile(query, currentUser);

        System.out.println("\n========================================================");
        System.out.println("[TEST MULTI-SUBJECT COMPOUND QUERY]");
        System.out.println("Query: '" + query + "'");
        System.out.println("Seed: " + plan.subjectPipeline().seed());
        System.out.println("Steps: " + plan.subjectPipeline().steps());
        System.out.println("Condition: " + plan.conditionTree());
        System.out.println("Projections: " + plan.projections());
        System.out.println("========================================================\n");
    }

    @Test
    void rejectsModelPlanThatSubstitutesDepartmentManagerForBranchDirector() {
        GeminiChatClient model = Mockito.mock(GeminiChatClient.class);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(Mockito.anyString(), Mockito.anyString())).thenReturn("""
                {"seedType":"SELF","pipelineSteps":["MANAGER"],"conditionTree":null,
                 "projections":[{"attribute":"USER_FULL_NAME","queryOp":"ASK"}]}
                """);
        SemanticConditionCompiler withModel = new SemanticConditionCompiler(null, model,
                new ObjectMapper(), userRepository, departmentRepository, branchRepository);

        StructuredQueryPlan plan = withModel.compile("Giám đốc chi nhánh của tôi là ai?", currentUser);
        assertEquals(List.of(RelationOp.BRANCH, RelationOp.BRANCH_MANAGER),
                plan.subjectPipeline().steps(), plan.toString());
        assertFalse(plan.subjectPipeline().steps().contains(RelationOp.MANAGER));
    }

    @Test
    void rejectsModelPlanThatTurnsContextPersonIntoSelf() {
        GeminiChatClient model = Mockito.mock(GeminiChatClient.class);
        when(model.isAvailable()).thenReturn(true);
        when(model.generateResponse(Mockito.anyString(), Mockito.anyString())).thenReturn("""
                {"seedType":"SELF","pipelineSteps":[],"conditionTree":null,
                 "projections":[{"attribute":"CHECKOUT_TIME","queryOp":"ASK"}]}
                """);
        SemanticConditionCompiler withModel = new SemanticConditionCompiler(null, model,
                new ObjectMapper(), userRepository, departmentRepository, branchRepository);

        StructuredQueryPlan plan = withModel.compile("người này hôm nay đã checkin chưa", currentUser);
        assertEquals(SeedType.CONTEXT_USER, plan.subjectPipeline().seed().type(), plan.toString());
        assertEquals(AttributeKey.CHECKIN_TIME, plan.projections().get(0).attribute());
    }

    @Test
    @DisplayName("COMPILER: Câu hỏi nhắc tên phòng ban -> Nhận diện Seed là NAMED_DEPARTMENT")
    void shouldCompileNamedDepartmentInquiry() {
        Department itDept = Department.builder().id(10L).departmentName("Phòng Công Nghệ").build();
        when(departmentRepository.findAll()).thenReturn(List.of(itDept));

        StructuredQueryPlan plan = compiler.compile("Danh sách nhân sự phòng Công Nghệ", currentUser);

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("Phòng Công Nghệ", plan.subjectPipeline().seed().nameFilter());
    }

    @Test
    @DisplayName("COMPILER: Chuỗi >= 3 quan hệ bắc cầu duyệt phải-sang-trái -> Sinh [MANAGER, DEPARTMENT, MEMBERS]")
    void shouldCompileMultiHopTransitiveRelationsRightToLeft() {
        User targetA = User.builder().id(50L).fullName("Nguyễn Văn A").email("a@congty.com").build();
        when(userRepository.findAll()).thenReturn(List.of(currentUser, targetA));

        StructuredQueryPlan plan = compiler.compile(
                "nhân viên trong phòng của quản lý của Nguyễn Văn A",
                currentUser
        );

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_USER, plan.subjectPipeline().seed().type());
        assertEquals("Nguyễn Văn A", plan.subjectPipeline().seed().nameFilter());

        List<RelationOp> steps = plan.subjectPipeline().steps();
        assertNotNull(steps);
        assertTrue(steps.size() >= 3, "Phải sinh ra ít nhất 3 bước nhảy quan hệ bắc cầu");
        assertEquals(
                List.of(RelationOp.MANAGER, RelationOp.DEPARTMENT, RelationOp.MEMBERS),
                steps
        );
    }

    @Test
    @DisplayName("COMPILER: Kết hợp >= 3 điều kiện thuộc 3 Domain khác nhau (SCHEDULE + ATTENDANCE + ADJUSTMENT)")
    void shouldCompileMultiDomainConditionsIntoLogicalGroupAndNode() {
        StructuredQueryPlan plan = compiler.compile(
                "những ai làm ca sáng, đi muộn và chưa có đơn giải trình",
                currentUser
        );

        assertNotNull(plan);
        ConditionNode tree = plan.conditionTree();
        assertNotNull(tree, "Phải trích xuất được cây điều kiện");
        assertInstanceOf(ConditionNode.LogicalGroupNode.class, tree);

        ConditionNode.LogicalGroupNode group = (ConditionNode.LogicalGroupNode) tree;
        assertEquals(LogicalOp.AND, group.operator());
        assertEquals(3, group.children().size(), "Phải có đúng 3 điều kiện nguyên tử");

        Set<BusinessDomain> domains = group.children().stream()
                .filter(c -> c instanceof ConditionNode.AtomicPredicateNode)
                .map(c -> ((ConditionNode.AtomicPredicateNode) c).attribute().domain())
                .collect(Collectors.toSet());

        assertTrue(domains.contains(BusinessDomain.SCHEDULE), "Phải chứa điều kiện thuộc SCHEDULE");
        assertTrue(domains.contains(BusinessDomain.ATTENDANCE), "Phải chứa điều kiện thuộc ATTENDANCE");
        assertTrue(domains.contains(BusinessDomain.ADJUSTMENT), "Phải chứa điều kiện thuộc ADJUSTMENT");

        ConditionNode.AtomicPredicateNode adjPredicate = group.children().stream()
                .map(c -> (ConditionNode.AtomicPredicateNode) c)
                .filter(p -> p.attribute() == AttributeKey.ADJUSTMENT_REQUESTS)
                .findFirst()
                .orElseThrow();
        assertEquals(ComparisonOp.IS_EMPTY, adjPredicate.operator(), "Mệnh đề 'chưa có đơn giải trình' phải mang toán tử IS_EMPTY");
    }

    @Test
    @DisplayName("COMPILER: Multi-Projection kèm trích xuất claimedValue cho QueryOp.VERIFY")
    void shouldCompileMultiProjectionWithVerifyClaimedValue() {
        StructuredQueryPlan plan = compiler.compile(
                "mức lương cơ bản của tôi là 20 triệu đúng không và số ngày phép năm khả dụng của tôi",
                currentUser
        );

        assertNotNull(plan);
        List<ProjectionClause> projections = plan.projections();
        assertNotNull(projections);
        assertEquals(2, projections.size(), "Phải bóc tách được 2 mệnh đề chiếu độc lập");

        ProjectionClause first = projections.get(0);
        assertEquals(AttributeKey.BASE_SALARY, first.attribute());
        assertEquals(QueryOp.VERIFY, first.queryOp());
        assertEquals(20_000_000.0, (Double) first.claimedValue(), 0.01);

        ProjectionClause second = projections.get(1);
        assertEquals(AttributeKey.LEAVE_BALANCE, second.attribute());
    }

    @Test
    @DisplayName("COMPILER (STAGE 5): Nhận diện đại từ ngữ cảnh CONTEXT_USER, CONTEXT_DEPARTMENT và tách bước quan hệ phía trước")
    void shouldCompileContextPronounsAndPrefixRelationSteps() {
        // 1. "Thế nhân viên của người đó có ai đi muộn không?" -> CONTEXT_USER + [SUBORDINATES] + điều kiện đi muộn
        StructuredQueryPlan plan1 = compiler.compile(
                "Thế nhân viên của người đó có ai đi muộn không?",
                currentUser
        );
        assertEquals(SeedType.CONTEXT_USER, plan1.subjectPipeline().seed().type());
        assertTrue(
                plan1.subjectPipeline().steps().contains(RelationOp.SUBORDINATES)
                        || plan1.subjectPipeline().steps().contains(RelationOp.MEMBERS),
                "Phải tách được bước nhảy quan hệ nhân viên trước 'người đó'"
        );
        assertNotNull(plan1.conditionTree(), "Phải bóc tách được điều kiện đi muộn");

        // 2. "Trưởng phòng của người đó là ai?" -> CONTEXT_USER + [MANAGER]
        StructuredQueryPlan plan2 = compiler.compile(
                "Trưởng phòng của người đó là ai?",
                currentUser
        );
        assertEquals(SeedType.CONTEXT_USER, plan2.subjectPipeline().seed().type());
        assertEquals(List.of(RelationOp.MANAGER), plan2.subjectPipeline().steps());

        // 3. "Trong phòng đó có ai đi muộn không?" -> CONTEXT_DEPARTMENT + [MEMBERS]
        StructuredQueryPlan plan3 = compiler.compile(
                "Trong phòng đó có ai đi muộn không?",
                currentUser
        );
        assertEquals(SeedType.CONTEXT_DEPARTMENT, plan3.subjectPipeline().seed().type());
        assertEquals(List.of(RelationOp.MEMBERS), plan3.subjectPipeline().steps());
    }

    @Test
    @DisplayName("COMPILER (STAGE 5): Câu hỏi lược giản nối tiếp ('Còn Nguyễn Văn A thì sao?') kế thừa ProjectionClause từ lượt trước")
    void shouldInheritProjectionForEllipticalFollowUpQuery() {
        User targetA = User.builder().id(50L).fullName("Nguyễn Văn A").email("a@congty.com").build();
        when(userRepository.findAll()).thenReturn(List.of(currentUser, targetA));

        compiler.getConversationEntityMemory().recordTurn(
                currentUser.getId(),
                List.of(EntityRef.user(1L, "Nguyễn Văn Tôi")),
                null,
                null,
                List.of(ProjectionClause.ask(AttributeKey.BASE_SALARY))
        );

        StructuredQueryPlan plan = compiler.compile("Còn Nguyễn Văn A thì sao?", currentUser);
        assertEquals(SeedType.NAMED_USER, plan.subjectPipeline().seed().type());
        assertEquals("Nguyễn Văn A", plan.subjectPipeline().seed().nameFilter());
        assertFalse(plan.projections().isEmpty());
        assertEquals(AttributeKey.BASE_SALARY, plan.projections().get(0).attribute(),
                "Phải kế thừa thuộc tính BASE_SALARY từ lượt hội thoại trước");
    }

    @Test
    @DisplayName("COMPILER (STAGE 5): Nhận diện toán tử xếp hạng cực trị MAX, MIN và giới hạn TOP N")
    void shouldCompileExtremumMaxMinAndTopLimitProjections() {
        Department techDept = Department.builder().id(10L).departmentName("Phòng Kỹ thuật").build();
        when(departmentRepository.findAll()).thenReturn(List.of(techDept));

        // 1. MAX đi muộn tháng này (topLimit = 1)
        StructuredQueryPlan maxLatePlan = compiler.compile(
                "Trong phòng Kỹ thuật tháng này ai đi muộn nhiều nhất?",
                currentUser
        );
        assertEquals(SeedType.NAMED_DEPARTMENT, maxLatePlan.subjectPipeline().seed().type());
        assertNull(maxLatePlan.conditionTree(), "Mệnh đề cực trị không được biến thành điều kiện lọc cứng");
        ProjectionClause proj1 = maxLatePlan.projections().get(0);
        assertEquals(QueryOp.MAX, proj1.queryOp());
        assertEquals(AttributeKey.MONTHLY_LATE_COUNT, proj1.attribute());
        assertEquals(1, proj1.topLimit());

        // 2. Top 3 người đi muộn nhiều nhất tháng này (topLimit = 3)
        StructuredQueryPlan top3Plan = compiler.compile(
                "Top 3 người đi muộn nhiều nhất tháng này",
                currentUser
        );
        ProjectionClause proj2 = top3Plan.projections().get(0);
        assertEquals(QueryOp.MAX, proj2.queryOp());
        assertEquals(AttributeKey.MONTHLY_LATE_COUNT, proj2.attribute());
        assertEquals(3, proj2.topLimit());

        // 3. MIN giờ check-in hôm nay ("sớm nhất")
        StructuredQueryPlan minCheckinPlan = compiler.compile(
                "Hôm nay ai check-in sớm nhất?",
                currentUser
        );
        ProjectionClause proj3 = minCheckinPlan.projections().get(0);
        assertEquals(QueryOp.MIN, proj3.queryOp());
        assertEquals(AttributeKey.CHECKIN_TIME, proj3.attribute());
    }

    @Test
    @DisplayName("COMPILER: Câu hỏi thời gian tương lai 'ngày mai tôi checkin chưa' -> Seed là SELF, steps rỗng, timeWindow là TOMORROW")
    void shouldCompileTomorrowSelfCheckInQuery() {
        StructuredQueryPlan plan = compiler.compile("ngày mai tôi checkin chưa", currentUser);

        assertNotNull(plan);
        assertEquals(SeedType.SELF, plan.subjectPipeline().seed().type());
        assertTrue(plan.subjectPipeline().steps().isEmpty(), "Không được gán nhầm trạng ngữ thời gian thành bước quan hệ: " + plan.subjectPipeline().steps());
        assertNull(plan.conditionTree(), "Câu hỏi cá nhân không được sinh filter condition");
        assertFalse(plan.projections().isEmpty());
        ProjectionClause p = plan.projections().get(0);
        assertEquals(AttributeKey.CHECKIN_TIME, p.attribute());
        assertNotNull(p.timeWindow());
        assertEquals("TOMORROW", p.timeWindow().scope());
    }

    @Test
    @DisplayName("COMPILER: Câu hỏi ngày cụ thể quá khứ 'ngày 06/11 tôi checkin chưa' -> Seed là SELF, steps rỗng, timeWindow là SPECIFIC 06/11")
    void shouldCompilePastSpecificDateSelfCheckInQuery() {
        StructuredQueryPlan plan = compiler.compile("ngày 06/11 tôi checkin chưa", currentUser);

        assertNotNull(plan);
        assertEquals(SeedType.SELF, plan.subjectPipeline().seed().type());
        assertTrue(plan.subjectPipeline().steps().isEmpty(), "Không được gán nhầm 'ngày 06/11' thành bước quan hệ: " + plan.subjectPipeline().steps());
        assertNull(plan.conditionTree(), "Câu hỏi cá nhân không được sinh filter condition");
        assertFalse(plan.projections().isEmpty());
        ProjectionClause p = plan.projections().get(0);
        assertEquals(AttributeKey.CHECKIN_TIME, p.attribute());
        assertNotNull(p.timeWindow());
        assertEquals("SPECIFIC", p.timeWindow().scope());
        assertEquals(6, p.timeWindow().date().getDayOfMonth());
        assertEquals(11, p.timeWindow().date().getMonthValue());
    }
}
