package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.context.SituationalContextResolver;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.learning.ResponseTemplateSpec;
import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
import com.attendance.module.chatbot.engine.learning.ToolRecipeDistiller;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.logic.QueryOp;
import com.attendance.module.chatbot.engine.subject.DomainScopePolicy;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.subject.SeedOrigin;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.chatbot.engine.tool.StructuredQueryTool;
import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Kiểm chứng toàn bộ bản sửa lỗi rà soát Chatbot (P0 + P1 + P2)")
class ChatbotAuditFixesVerificationTest {

    @Test
    @DisplayName("P0.1 + P0.2: targetName luôn ép EXPLICIT_NAME (không để SELF đè) và tự nối RelationOp.MEMBERS khi hỏi liên hệ nhân sự phòng ban")
    void shouldOverrideSelfOriginWithExplicitNameAndAttachMembersForDepartmentContact() {
        Map<String, Object> args = Map.of(
                "entity", "DEPARTMENT",
                "origin", "SELF",
                "targetName", "Tài chính Kế toán",
                "aspects", List.of("DEPARTMENT.name", "USER.email")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Liên hệ với ai trong phòng Tài chính Kế toán?");

        assertNotNull(plan);
        assertEquals(SeedOrigin.EXPLICIT_NAME, plan.subjectPipeline().seed().origin());
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("Tài chính Kế toán", plan.subjectPipeline().seed().nameFilter());
        assertTrue(plan.subjectPipeline().steps().contains(RelationOp.MEMBERS),
                "Phải tự gắn RelationOp.MEMBERS khi hỏi liên hệ/USER.* trong DEPARTMENT");
        assertEquals(QueryOp.LIST, plan.projections().get(0).queryOp());
    }

    @Test
    @DisplayName("P0.1: Hỏi phòng ban của chính mình (entity=DEPARTMENT, origin=SELF, targetName=null) nối SELF -> DEPARTMENT")
    void shouldAttachDepartmentRelationWhenQueryingOwnDepartment() {
        Map<String, Object> args = Map.of(
                "entity", "DEPARTMENT",
                "origin", "SELF",
                "aspects", List.of("DEPARTMENT.name")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Phòng ban của tôi là gì?");

        assertNotNull(plan);
        assertEquals(SeedOrigin.SELF, plan.subjectPipeline().seed().origin());
        assertEquals(List.of(RelationOp.DEPARTMENT), plan.subjectPipeline().steps());
    }

    @Test
    @DisplayName("P0.4: clearEntityFocus chỉ xóa focus thực thể, giữ nguyên lịch sử hội thoại turnsStore")
    void shouldKeepTurnsHistoryWhenClearingEntityFocus() {
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-audit-1");
        try {
            memory.appendTurnToCache(10L, "Lương cơ bản của tôi?", "Lương cơ bản là 15.000.000 VNĐ");
            memory.recordTurn(10L, List.of(), new EntityRef(5L, EntityType.DEPARTMENT, "Phòng Tài chính Kế toán"), null, List.of());

            memory.clearEntityFocus(10L);

            assertTrue(memory.getSnapshot(10L).isEmpty(), "Focus thực thể cũ phải được xóa");
            assertEquals(1, memory.getRecentTurns(10L).size(), "Lịch sử turns phải được giữ nguyên");
        } finally {
            memory.useConversation(null);
        }
    }

    @Test
    @DisplayName("P0.6: DEPARTMENT trả dữ liệu thật với matchingUserIds rỗng không bị đánh nhầm EMPTY_RESULT")
    void shouldNotMisclassifyDepartmentMetadataAsEmptyResult() {
        StructuredTemplateRenderer renderer = new StructuredTemplateRenderer();
        var result = new QueryPlanExecutor.ExecutionResult(
                null,
                Set.of(),
                Set.of(),
                Set.of(),
                "Phòng **Tài chính Kế toán** — Phụ trách tài chính, kế toán và bảng lương.",
                QueryPlanExecutor.ResolutionStatus.ANSWER
        );
        ResponseTemplateSpec spec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate("Dưới đây là thông tin {{TARGET_NAME}}:", Map.of(), null, null),
                new ResponseTemplateSpec.NoDataTemplate("Không tìm thấy phòng ban.", null)
        );

        var blockOpt = renderer.renderBlock("call-1", 0, "DEPARTMENT", result, spec, "Tài chính Kế toán", null);
        assertTrue(blockOpt.isPresent());
        assertEquals(StructuredTemplateRenderer.BlockOutcome.HAS_DATA, blockOpt.get().outcome());
        assertTrue(blockOpt.get().bodyText().contains("Tài chính Kế toán"));
        assertFalse(blockOpt.get().bodyText().contains("Không tìm thấy"));
    }

    @Test
    @DisplayName("P1.1: Hỏi lại cùng 1 câu trong 60s khi lượt trước là ONLINE (exemplarId=null) không bị phạt Implicit Re-ask")
    void shouldNotTriggerImplicitReaskRejectionWhenPreviousTurnWasOnline() {
        ChatbotExemplarService exemplarService = mock(ChatbotExemplarService.class);
        ToolRecipeDistiller distiller = mock(ToolRecipeDistiller.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-25T09:00:00Z"), ZoneOffset.UTC);

        ChatbotExecutionRouter router = new ChatbotExecutionRouter(exemplarService, distiller, null, fixedClock);
        router.recordLastTurn(1L, "nếu tôi đi muộn 14 phút thì sao", null, List.of());

        var ctx = new ChatbotExecutionRouter.RoutingContext(
                1L, "nếu tôi đi muộn 14 phút thì sao", false, true, true, false, false);
        var decision = router.decide(ctx);

        assertFalse(decision.rejectionTriggered(), "Không được trigger rejection khi lượt trước là ONLINE");
        assertEquals(ChatbotExecutionRouter.ExecutionTarget.OFFLINE, decision.target());
        assertEquals("PUBLIC_POLICY_CACHE", decision.reason());
        verifyNoInteractions(distiller);
    }

    @Test
    @DisplayName("P1.1: Lần phạt Negative Feedback đầu tiên chỉ hạ isVerified=false, chưa tắt isActive=false vĩnh viễn")
    void shouldUnverifyWithoutDeactivatingOnFirstNegativeFeedback() {
        ChatbotExemplarRepository repo = mock(ChatbotExemplarRepository.class);
        ChatbotExemplarService exemplarService = mock(ChatbotExemplarService.class);
        ToolRecipeDistiller distiller = new ToolRecipeDistiller(null, new ObjectMapper());
        ReflectionTestUtils.setField(distiller, "exemplarRepository", repo);
        ReflectionTestUtils.setField(distiller, "chatbotExemplarService", exemplarService);

        ChatbotExemplar exemplar = ChatbotExemplar.builder()
                .id(77L)
                .usageCount(1)
                .positiveFeedback(1)
                .negativeFeedback(0)
                .isVerified(true)
                .isActive(true)
                .build();
        when(repo.findById(77L)).thenReturn(Optional.of(exemplar));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        distiller.recordNegativeFeedback(77L);

        assertFalse(Boolean.TRUE.equals(exemplar.getIsVerified()), "Phải hạ isVerified = false");
        assertTrue(Boolean.TRUE.equals(exemplar.getIsActive()), "Lần phạt đầu không được vô hiệu hóa vĩnh viễn isActive = false");
        verify(exemplarService).evictFromMemoryIndex(77L);
    }

    @Test
    @DisplayName("P1.3: Lỗi chính tả nhẹ 'nếi tôi đi muộn 14 phút thì sao' vẫn được nhận diện là câu tình huống")
    void shouldRecognizeSituationalInquiryWithMinorTypo() {
        assertTrue(SituationalContextResolver.isSituationalInquiry("nếi tôi đi muộn 14 phút thì sao"));
    }

    @Test
    @DisplayName("DomainScopePolicy: Catalog Domain (USER/DEPARTMENT/BRANCH) với filter rỗng mặc định ALL + LIST, không rơi về SELF")
    void shouldDefaultCatalogDomainWithEmptyFilterToAllList() {
        Map<String, Object> args = Map.of(
                "entity", "USER",
                "filter", Map.of(),
                "aspects", List.of("USER.fullName", "USER.email", "USER.jobTitle")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Thông tin nhân viên trong công ty", "cho t xin thông tin của toàn bộ nhân viên trong công ty");

        assertNotNull(plan);
        assertEquals(SeedOrigin.ALL, plan.subjectPipeline().seed().origin());
        assertEquals(QueryOp.LIST, plan.projections().get(0).queryOp());
        assertTrue(plan.projections().get(0).topLimit() >= 20);
    }

    @Test
    @DisplayName("DomainScopePolicy: entity=USER + filter.departmentName tự ánh xạ NAMED_DEPARTMENT + RelationOp.MEMBERS + LIST")
    void shouldResolveDepartmentFilterOnUserEntityToMembersList() {
        Map<String, Object> args = Map.of(
                "entity", "USER",
                "filter", Map.of("departmentName", "Tài chính Kế toán"),
                "aspects", List.of("USER.fullName", "USER.email")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Liên hệ với ai trong phòng Tài chính Kế toán?");

        assertNotNull(plan);
        assertEquals(SeedOrigin.EXPLICIT_NAME, plan.subjectPipeline().seed().origin());
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("Tài chính Kế toán", plan.subjectPipeline().seed().nameFilter());
        assertEquals(List.of(RelationOp.MEMBERS), plan.subjectPipeline().steps());
        assertEquals(QueryOp.LIST, plan.projections().get(0).queryOp());
    }

    @Test
    @DisplayName("DomainScopePolicy: Lọc sạch danh từ chung ('nhân viên', 'toàn bộ nhân viên trong công ty') nhưng giữ tên riêng hợp lệ")
    void shouldSanitizeGenericDomainNounsOutOfExplicitTargetName() {
        assertNull(DomainScopePolicy.sanitizeExplicitTargetName("Nhân viên"));
        assertNull(DomainScopePolicy.sanitizeExplicitTargetName("toàn bộ nhân viên trong công ty"));
        assertNull(DomainScopePolicy.sanitizeExplicitTargetName("các phòng ban"));
        assertEquals("Phòng Tài chính Kế toán", DomainScopePolicy.sanitizeExplicitTargetName("Phòng Tài chính Kế toán"));
        assertEquals("Nguyễn Minh Anh", DomainScopePolicy.sanitizeExplicitTargetName("Nguyễn Minh Anh"));
    }

    @Test
    @DisplayName("Closed-Loop Self-Learning: gắn ngược exemplarId sau lượt ONLINE giúp EXPLICIT rejection phạt đúng mẫu vừa học và giữ câu gốc để học lại")
    void shouldPenalizeJustLearnedOnlineExemplarAndPreserveOriginalQueryForRecovery() {
        ChatbotExemplarService exemplarService = mock(ChatbotExemplarService.class);
        ToolRecipeDistiller distiller = mock(ToolRecipeDistiller.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-25T09:40:00Z"), ZoneOffset.UTC);

        ChatbotExecutionRouter router = new ChatbotExecutionRouter(exemplarService, distiller, null, fixedClock);
        // Lượt 1: ONLINE hoàn tất (ban đầu exemplarId=null), sau đó nền distill xong và gắn ngược exemplarId=75
        router.recordLastTurn(1L, "cho t xin thông tin của toàn bộ nhân viên trong công ty", null, List.of());
        router.attachLearnedExemplar(1L, "cho t xin thông tin của toàn bộ nhân viên trong công ty", 75L);

        // Lượt 2: user bác bỏ -> phải phạt đúng exemplarId=75 và lưu lại câu gốc sạch để recovery học lại
        var ctx = new ChatbotExecutionRouter.RoutingContext(
                1L, "sai rồi, toàn bộ nhân viên mà", false, false, true, false, false);
        var decision = router.decide(ctx);

        assertTrue(decision.rejectionTriggered());
        assertEquals(ChatbotExecutionRouter.ExecutionTarget.ONLINE, decision.target());
        verify(distiller).recordNegativeFeedback(75L);
        assertEquals(
                Optional.of("cho t xin thông tin của toàn bộ nhân viên trong công ty"),
                router.consumeRejectedOriginalQuery(1L)
        );
    }

    @Test
    @DisplayName("USER + filter.branchName + jobTitle ('Giám đốc Chi nhánh' / 'lãnh đạo'): đi thẳng tới lãnh đạo chi nhánh và chống LLM tự bịa userName")
    void shouldResolveBranchHeadViaUserFilterAndRejectHallucinatedUserName() {
        Map<String, Object> args = Map.of(
                "entity", "USER",
                "filter", Map.of(
                        "userName", "Nguyễn Hoàng Phúc",
                        "branchName", "Chi nhánh Hà Nội",
                        "jobTitle", "Giám đốc Chi nhánh"
                ),
                "aspects", List.of("USER.fullName", "USER.email", "USER.jobTitle", "BRANCH.name")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Thông tin chi tiết về Giám đốc Chi nhánh Hà Nội", "thông tin chi tiết về giám đôc chi nhánh hà nội");

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_BRANCH, plan.subjectPipeline().seed().type());
        assertEquals("Chi nhánh Hà Nội", plan.subjectPipeline().seed().nameFilter());
        assertEquals(List.of(RelationOp.BRANCH_MANAGER), plan.subjectPipeline().steps());
    }

    @Test
    @DisplayName("USER + filter.departmentName + jobTitle ('Trưởng phòng'): đi thẳng tới trưởng phòng ban")
    void shouldResolveDepartmentHeadViaUserFilter() {
        Map<String, Object> args = Map.of(
                "entity", "USER",
                "filter", Map.of(
                        "departmentName", "Phòng Kinh doanh",
                        "jobTitle", "Trưởng phòng"
                ),
                "aspects", List.of("USER.fullName", "USER.email", "USER.jobTitle")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Trưởng phòng Kinh doanh là ai?");

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_DEPARTMENT, plan.subjectPipeline().seed().type());
        assertEquals("Phòng Kinh doanh", plan.subjectPipeline().seed().nameFilter());
        assertEquals(List.of(RelationOp.MANAGER), plan.subjectPipeline().steps());
    }

    @Test
    @DisplayName("USER + filter.jobTitle cụ thể ('Nhân viên') trên toàn chi nhánh: dựng ConditionTree lọc JOB_TITLE trên tập USER của chi nhánh")
    void shouldBuildJobTitleConditionTreeOnBranchUsers() {
        Map<String, Object> args = Map.of(
                "entity", "USER",
                "filter", Map.of(
                        "branchName", "Chi nhánh Hà Nội",
                        "jobTitle", "Nhân viên"
                ),
                "aspects", List.of("USER.fullName", "USER.email", "USER.jobTitle")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Danh sách nhân viên tại Chi nhánh Hà Nội");

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_BRANCH, plan.subjectPipeline().seed().type());
        assertEquals(List.of(RelationOp.MEMBERS), plan.subjectPipeline().steps());
        assertNotNull(plan.conditionTree(), "Phải dựng ConditionTree lọc theo JOB_TITLE");
        assertEquals(QueryOp.LIST, plan.projections().get(0).queryOp());
    }

    @Test
    @DisplayName("EntitySchemaRegistry Rebind: LLM đặt 'Chi nhánh Hà Nội' nhầm vào departmentName -> tự động sửa về NAMED_BRANCH + BRANCH_MANAGER")
    void shouldRebindBranchPlacedInDepartmentNameViaEntityRegistry() {
        EntitySchemaRegistry registry = mock(EntitySchemaRegistry.class);
        when(registry.findEntity(any(), anyString())).thenReturn(Optional.empty());
        when(registry.findEntity(EntityType.BRANCH, "Chi nhánh Hà Nội"))
                .thenReturn(Optional.of(new EntitySchemaRegistry.EntityLookupResult(EntityType.BRANCH, 2L, "Chi nhánh Hà Nội", null)));

        Map<String, Object> args = Map.of(
                "entity", "USER",
                "filter", Map.of("departmentName", "Chi nhánh Hà Nội"),
                "aspects", List.of("USER.fullName", "USER.email", "USER.jobTitle")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Thông tin lãnh đạo của chi nhánh Hà Nội", "thông tin lãnh đạo của chi nhánh hà nội ??", registry);

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_BRANCH, plan.subjectPipeline().seed().type());
        assertEquals("Chi nhánh Hà Nội", plan.subjectPipeline().seed().nameFilter());
        assertEquals(List.of(RelationOp.BRANCH_MANAGER), plan.subjectPipeline().steps());
    }

    @Test
    @DisplayName("EntitySchemaRegistry Rebind: LLM đặt 'Chi nhánh Hà Nội' nhầm vào userName và 'Trưởng phòng' vào departmentName -> tự phân loại đúng ô")
    void shouldRebindCrossSlotMisplacementsAcrossAllFilterFieldsViaEntityRegistry() {
        EntitySchemaRegistry registry = mock(EntitySchemaRegistry.class);
        when(registry.findEntity(any(), anyString())).thenReturn(Optional.empty());
        when(registry.findEntity(EntityType.BRANCH, "Chi nhánh Hà Nội"))
                .thenReturn(Optional.of(new EntitySchemaRegistry.EntityLookupResult(EntityType.BRANCH, 2L, "Chi nhánh Hà Nội", null)));
        when(registry.findEntity(EntityType.JOB_TITLE, "Giám đốc Chi nhánh"))
                .thenReturn(Optional.of(new EntitySchemaRegistry.EntityLookupResult(EntityType.JOB_TITLE, 5L, "Giám đốc Chi nhánh", null)));

        Map<String, Object> args = Map.of(
                "entity", "USER",
                "filter", Map.of(
                        "userName", "Chi nhánh Hà Nội",
                        "departmentName", "Giám đốc Chi nhánh"
                ),
                "aspects", List.of("USER.fullName", "USER.email", "USER.jobTitle")
        );

        StructuredQueryPlan plan = StructuredQueryTool.buildPlanFromStructuredArgs(
                args, "Giám đốc Chi nhánh Hà Nội là ai?", "giám đốc chi nhánh hà nội là ai?", registry);

        assertNotNull(plan);
        assertEquals(SeedType.NAMED_BRANCH, plan.subjectPipeline().seed().type());
        assertEquals("Chi nhánh Hà Nội", plan.subjectPipeline().seed().nameFilter());
        assertEquals(List.of(RelationOp.BRANCH_MANAGER), plan.subjectPipeline().steps());
    }
}
