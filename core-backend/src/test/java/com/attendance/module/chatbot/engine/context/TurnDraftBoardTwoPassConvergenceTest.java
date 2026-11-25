package com.attendance.module.chatbot.engine.context;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.contract.AttendanceExplanationContract;
import com.attendance.module.chatbot.engine.action.contract.LeaveRequestContract;
import com.attendance.module.chatbot.engine.action.contract.PayrollAdjustmentContract;
import com.attendance.module.chatbot.engine.action.contract.ShiftChangeRequestContract;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.learning.StructuredTemplateRenderer;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.PolicySearchTool;
import com.attendance.module.chatbot.engine.tool.StructuredQueryTool;
import com.attendance.module.chatbot.service.PolicyChatService;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.chatbot.service.UnifiedAgentOrchestrator;
import com.attendance.module.chatbot.service.client.AgentMessage;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("TurnDraftBoard 2-Pass Convergence Loop (OPEN -> PRIMARY_FILLED -> SEALED) & SituationalContextResolver Tests")
class TurnDraftBoardTwoPassConvergenceTest {

    private User employee;
    private ConversationEntityMemory entityMemory;
    private ActionRegistry actionRegistry;
    private DataScopeService dataScopeService;
    private SituationalContextResolver situationalResolver;

    @BeforeEach
    void setUp() {
        employee = User.builder()
                .id(10L)
                .fullName("Lê Hoàng Nam")
                .email("nam.le@demo.local")
                .role("ROLE_EMPLOYEE")
                .build();

        entityMemory = new ConversationEntityMemory();
        dataScopeService = mock(DataScopeService.class);
        when(dataScopeService.canAccessUser(eq(10L), anyString())).thenReturn(false);

        ActionContract adminOnlyContract = new ActionContract() {
            @Override
            public String getActionCode() {
                return "ACTIVATE_COMPANY_POLICY";
            }

            @Override
            public String getRequiredPermission() {
                return "policy:manage";
            }

            @Override
            public String getTitle() {
                return "Kích hoạt quy chế công ty";
            }

            @Override
            public List<String> getRequiredSlots() {
                return List.of("policyId");
            }
        };

        actionRegistry = new ActionRegistry(List.of(
                new LeaveRequestContract(),
                new AttendanceExplanationContract(),
                new ShiftChangeRequestContract(),
                new PayrollAdjustmentContract(),
                adminOnlyContract
        ));

        situationalResolver = new SituationalContextResolver(entityMemory, actionRegistry, dataScopeService);
    }

    @Test
    @DisplayName("1. Fast Seal ở Nhịp 1 (DIRECT_MODE, không chạm biên) & Safety Bypass (UNAUTHORIZED_FULL không bao giờ sang Nhịp 2)")
    void fastSealsDirectQueryAndSafetyBypassAtPass1WithoutRunningPass2() {
        // A. Câu tra cứu thẳng DIRECT_MODE, dữ kiện bình thường (12 ngày phép > 0) -> Fast Seal ngay ở Nhịp 1
        String directMsg = "kiểm tra số ngày phép năm còn lại của tôi";
        assertEquals(InquiryResolutionMode.DIRECT_MODE, SituationalContextResolver.classifyResolutionMode(directMsg));

        TurnDraftBoard directBoard = new TurnDraftBoard(directMsg, InquiryResolutionMode.DIRECT_MODE);
        DraftSlot directSlot = directBoard.openSlot("c1", 0, DraftSlot.SlotDomainType.DATABASE_QUERY, "LEAVE", directMsg);
        assertEquals(SlotSealState.OPEN, directSlot.getSealState());

        directBoard.runTwoPassConvergenceLoop(
                slot -> {
                    slot.fillPrimaryEvidence(
                            StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                            "- **Số ngày phép còn lại:** 12 ngày",
                            null,
                            false,
                            null,
                            false
                    );
                    assertEquals(SlotSealState.PRIMARY_FILLED, slot.getSealState());
                },
                slot -> fail("Câu DIRECT_MODE không chạm biên phải Fast Seal ở Nhịp 1, không được chạy Nhịp 2")
        );

        assertTrue(directBoard.allSlotsSealed());
        assertEquals(1, directBoard.getExecutedPasses(), "Chỉ được chạy đúng 1 nhịp cho câu tra cứu thẳng");
        assertEquals(SlotSealState.SEALED, directSlot.getSealState());
        assertEquals(1, directSlot.getSealedAtPass());
        assertEquals("DIRECT_FAST_SEAL_PASS_1", directSlot.getSealReason());
        assertFalse(directBoard.requiresGroundedReasoningSynthesis());

        // B. Chốt Kiểm Chứng 2: Ô bị UNAUTHORIZED_FULL (kể cả trong câu hỏi tình huống) -> Fast Seal ngay ở Nhịp 1, không bồi Action ở Nhịp 2
        String unauthSituationalMsg = "nếu lương của Nguyễn Minh Anh bị sai thì xử lý thế nào?";
        TurnDraftBoard unauthBoard = new TurnDraftBoard(unauthSituationalMsg, InquiryResolutionMode.SITUATIONAL_MODE);
        DraftSlot unauthSlot = unauthBoard.openSlot("c-unauth", 0, DraftSlot.SlotDomainType.DATABASE_QUERY, "PAYROLL", unauthSituationalMsg);

        unauthBoard.runTwoPassConvergenceLoop(
                slot -> slot.fillPrimaryEvidence(
                        StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL,
                        "Bạn không có quyền truy cập thông tin lương ngoài phạm vi được cấp phép.",
                        null,
                        false,
                        null,
                        false
                ),
                slot -> fail("Ô UNAUTHORIZED_FULL phải Fast Seal ở Nhịp 1, tuyệt đối không sang Nhịp 2")
        );

        assertTrue(unauthBoard.allSlotsSealed());
        assertEquals(1, unauthBoard.getExecutedPasses());
        assertEquals(1, unauthSlot.getSealedAtPass());
        assertEquals("SAFETY_BYPASS_FAST_SEAL_PASS_1", unauthSlot.getSealReason());
        assertNull(unauthSlot.getActionSupportGuidance());
        assertFalse(unauthBoard.requiresGroundedReasoningSynthesis(),
                "Toàn bộ ô bị chặn quyền RBAC không được gửi lên LLM lượt 2 (Zero-Oracle)");
    }

    @Test
    @DisplayName("2. Câu giả định nối tiếp ('Nếu sau 15 phút này mà chưa điểm danh thì sao?') -> Nhịp 2 lột vỏ giả định, nối ngữ cảnh lượt 1 từ ConversationEntityMemory & đính kèm Đơn giải trình chấm công")
    void pass2ResolvesContextualCarryOverFromEntityMemoryAndAttachesAttendanceExplanationAction() {
        // Lượt 1 đã lưu trong ConversationEntityMemory
        entityMemory.appendTurnToCache(
                employee.getId(),
                "Thời gian linh hoạt đầu giờ khi chấm công là bao lâu?",
                "Theo [VĂN BẢN: \"Quy chế chấm công 2026\" | HIỆU LỰC: 01/11/2026], thời gian linh hoạt đầu giờ là 15 phút đầu ca."
        );

        String turn2Msg = "Nếu sau 15 phút này mà chưa điểm danh thì sao?";
        assertEquals(InquiryResolutionMode.SITUATIONAL_MODE, SituationalContextResolver.classifyResolutionMode(turn2Msg));
        assertTrue(SituationalContextResolver.hasContextualCarryOverCue(turn2Msg));

        // Kiểm chứng lột vỏ từ nhiễu giả định & nối chủ đề lượt 1
        var ctxResolution = situationalResolver.resolveContextualPolicyQuery(turn2Msg, turn2Msg, employee.getId());
        assertTrue(ctxResolution.contextCarriedOver(), "Phải nối chủ đề lượt 1 từ ConversationEntityMemory");
        assertTrue(ctxResolution.resolvedQuery().toLowerCase().contains("thời gian linh hoạt đầu giờ"),
                "Query sau bồi ngữ cảnh phải chứa chủ đề lượt 1: " + ctxResolution.resolvedQuery());
        assertFalse(ctxResolution.cleanedQuery().toLowerCase().startsWith("nếu "),
                "Phải lột vỏ từ nhiễu giả định ở đầu câu: " + ctxResolution.cleanedQuery());

        // Mock PolicyEmbeddingService: query gốc có đại từ "15 phút này" bị trượt ở Nhịp 1 (trả rỗng),
        // nhưng query đã bồi ngữ cảnh ở Nhịp 2 tìm trúng điều khoản Điều 4!
        PolicyEmbeddingService embeddingService = mock(PolicyEmbeddingService.class);
        Policy policy = Policy.builder()
                .id(1L)
                .title("Quy chế chấm công 2026")
                .visibility(PolicyVisibility.PUBLIC)
                .effectiveFrom(LocalDate.of(2026, 11, 1))
                .isActive(true)
                .build();
        PolicyRepository policyRepo = mock(PolicyRepository.class);
        when(policyRepo.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(policy));
        when(policyRepo.findAllById(anySet())).thenReturn(List.of(policy));

        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenAnswer(inv -> {
                    String q = inv.getArgument(0);
                    if (q != null && q.toLowerCase().contains("thời gian linh hoạt đầu giờ")) {
                        return List.of(PolicyEmbeddingService.ScoredChunk.builder()
                                .chunkId(101L)
                                .policyId(1L)
                                .sectionCode("Điều 4")
                                .title("Xử lý đi muộn & quên chấm công")
                                .content("Quá 15 phút thời gian linh hoạt đầu giờ mà chưa ghi nhận điểm danh được tính là đi muộn hoặc thiếu chấm công; nhân viên có lý do chính đáng cần nộp Đơn giải trình chấm công trên hệ thống.")
                                .score(0.89)
                                .build());
                    }
                    return List.of();
                });

        // A. Kiểm chứng luồng Offline qua PolicyChatService
        AuthenticatedUserService authSvc = mock(AuthenticatedUserService.class);
        when(authSvc.getCurrentUser()).thenReturn(employee);
        PolicyChatService offlineChatService = new PolicyChatService(
                embeddingService, (ChatModelClient) null, policyRepo, authSvc, null);
        ReflectionTestUtils.setField(offlineChatService, "conversationEntityMemory", entityMemory);
        ReflectionTestUtils.setField(offlineChatService, "situationalContextResolver", situationalResolver);
        ReflectionTestUtils.setField(offlineChatService, "actionRegistry", actionRegistry);
        ReflectionTestUtils.setField(offlineChatService, "dataScopeService", dataScopeService);

        ChatRequest req = new ChatRequest();
        req.setMessage(turn2Msg);
        ChatResponse offlineResp = offlineChatService.chat(req);

        assertFalse(offlineResp.isFallback(), "Nhịp 2 bồi ngữ cảnh phải tìm trúng quy chế thay vì rơi vào fallback");
        assertTrue(offlineResp.getReply().contains("Quy chế chấm công 2026"));
        assertTrue(offlineResp.getReply().contains("CREATE_ATTENDANCE_EXPLANATION"),
                "Nhịp 2 phải đính kèm ActionContract CREATE_ATTENDANCE_EXPLANATION từ ActionRegistry: " + offlineResp.getReply());
        assertTrue(offlineResp.getReply().contains("Đơn giải trình chấm công"));
        assertFalse(offlineResp.getReply().contains("ACTIVATE_COMPANY_POLICY"),
                "Tuyệt đối không gợi ý ActionContract mà nhân viên không có quyền RBAC");
        assertEquals(1, offlineResp.getSources().size());

        // B. Kiểm chứng luồng Online qua PolicySearchTool + UnifiedAgentOrchestrator
        PolicySearchTool policyTool = new PolicySearchTool();
        ReflectionTestUtils.setField(policyTool, "embeddingService", embeddingService);
        ReflectionTestUtils.setField(policyTool, "policyRepository", policyRepo);
        ReflectionTestUtils.setField(policyTool, "conversationEntityMemory", entityMemory);
        ReflectionTestUtils.setField(policyTool, "situationalContextResolver", situationalResolver);

        ChatModelClient onlineClient = mock(ChatModelClient.class);
        when(onlineClient.isAvailable()).thenReturn(true);
        when(onlineClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("p1", PolicySearchTool.TOOL_NAME, Map.of("query", "sau 15 phút này mà chưa điểm danh"))
                )))
                .thenReturn(new ModelTurnResult(
                        "Theo Quy chế chấm công 2026 (01/11/2026), nếu sau 15 phút thời gian linh hoạt đầu giờ bạn vẫn chưa điểm danh thì hệ thống ghi nhận đi muộn hoặc thiếu chấm công. Nếu do quên hoặc sự cố thiết bị, bạn có thể tạo Đơn giải trình chấm công (CREATE_ATTENDANCE_EXPLANATION) để quản lý phê duyệt.",
                        List.of()
                ));

        UnifiedAgentOrchestrator orchestrator = new UnifiedAgentOrchestrator(new ChatbotToolRegistry(List.of(policyTool)));
        orchestrator.setOverrideChatClient(onlineClient);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", entityMemory);
        ReflectionTestUtils.setField(orchestrator, "situationalContextResolver", situationalResolver);

        Optional<ChatResponse> onlineResp = orchestrator.runLoop(turn2Msg, employee, Set.of(1L), null);
        assertTrue(onlineResp.isPresent());
        assertTrue(onlineResp.get().getReply().contains("Đơn giải trình chấm công"));
        assertEquals(1, onlineResp.get().getSources().size());

        // Kiểm chứng payload toolResult gửi lên LLM ở step 1 đã chứa cả quy chế bồi ngữ cảnh lẫn ActionContract
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AgentMessage>> msgCaptor = ArgumentCaptor.forClass(List.class);
        verify(onlineClient, times(2)).generateWithTools(anyString(), msgCaptor.capture(), anyList());
        List<AgentMessage> step1Messages = msgCaptor.getAllValues().get(1);
        boolean hasEnrichedToolOutput = step1Messages.stream()
                .anyMatch(m -> m.text() != null
                        && m.text().contains("Quy chế chấm công 2026")
                        && m.text().contains("CREATE_ATTENDANCE_EXPLANATION"));
        assertTrue(hasEnrichedToolOutput, "Kết quả Tool gửi lên LLM ở step 1 phải chứa bằng chứng đã bồi Nhịp 2");
    }

    @Test
    @DisplayName("3. Câu chạm biên ('tuần sau muốn nghỉ, phép năm còn 0 ngày') -> Nhịp 1 phát hiện LEAVE_BALANCE_ZERO, Nhịp 2 bồi CREATE_LEAVE_REQUEST & Online không cắt non ở step 0 để tổng hợp Grounded Reasoning 3 tầng")
    void pass2EnrichesZeroLeaveBalanceBoundaryStateAndSynthesizesThreeTierGroundedReasoning() {
        String boundaryMsg = "Tuần sau tôi muốn nghỉ 2 ngày, kiểm tra phép năm còn lại giúp tôi";

        QueryPlanExecutor executor = mock(QueryPlanExecutor.class);
        QueryPlanExecutor.ExecutionResult zeroLeaveResult = new QueryPlanExecutor.ExecutionResult(
                null,
                Set.of(employee.getId()),
                Set.of(employee.getId()),
                Set.of(),
                """
                Thông tin phép năm của **Lê Hoàng Nam**:
                - **Họ và tên:** Lê Hoàng Nam
                - **Số ngày phép còn lại:** 0 ngày
                """
        );
        when(executor.execute(any(com.attendance.module.chatbot.engine.ast.StructuredQueryPlan.class), eq(employee)))
                .thenReturn(zeroLeaveResult);
        when(executor.executeDeterministic(anyString(), eq(employee)))
                .thenReturn(zeroLeaveResult);

        // A. Kiểm chứng Online: StructuredQueryTool có responseTemplate nhưng chạm biên LEAVE_BALANCE == 0
        // -> KHÔNG cắt non ở step 0, chạy Nhịp 2 đính kèm CREATE_LEAVE_REQUEST và gọi LLM step 1 tổng hợp Grounded Reasoning 3 tầng!
        StructuredQueryTool queryTool = new StructuredQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(queryTool, "queryPlanExecutor", executor);
        ReflectionTestUtils.setField(queryTool, "templateRenderer", new StructuredTemplateRenderer());
        ReflectionTestUtils.setField(queryTool, "situationalContextResolver", situationalResolver);

        Map<String, Object> toolArgs = Map.of(
                "question", boundaryMsg,
                "entity", "LEAVE",
                "origin", "SELF",
                "aspects", List.of("LEAVE.balance"),
                "responseTemplate", Map.of(
                        "hasDataTemplate", Map.of(
                                "intro", "Thông tin phép năm của {{USER.fullName}}:",
                                "clauses", Map.of("LEAVE.balance", "Số ngày phép còn lại: {{LEAVE.balance}}")
                        ),
                        "noDataTemplate", Map.of("emptyText", "Chưa có dữ liệu phép năm.")
                )
        );

        ChatModelClient onlineClient = mock(ChatModelClient.class);
        when(onlineClient.isAvailable()).thenReturn(true);
        when(onlineClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c-leave", StructuredQueryTool.TOOL_NAME, toolArgs)
                )))
                .thenReturn(new ModelTurnResult(
                        "Hiện quỹ phép năm của bạn còn 0 ngày (Tầng 1 - Ground Truth). Tuy nhiên bạn vẫn có thể xin nghỉ vào tuần sau bằng cách trao đổi với quản lý hoặc tạo Đơn xin nghỉ phép (CREATE_LEAVE_REQUEST) theo diện Nghỉ không hưởng lương hoặc Nghỉ việc riêng (Tầng 2 & 3 - Applied Reasoning & Action Guidance).",
                        List.of()
                ));

        UnifiedAgentOrchestrator orchestrator = new UnifiedAgentOrchestrator(new ChatbotToolRegistry(List.of(queryTool)));
        orchestrator.setOverrideChatClient(onlineClient);
        ReflectionTestUtils.setField(orchestrator, "situationalContextResolver", situationalResolver);

        Optional<ChatResponse> onlineResp = orchestrator.runLoop(boundaryMsg, employee, Set.of(), null);
        assertTrue(onlineResp.isPresent());
        String onlineReply = onlineResp.get().getReply();
        assertTrue(onlineReply.contains("0 ngày"));
        assertTrue(onlineReply.contains("CREATE_LEAVE_REQUEST"));
        assertTrue(onlineReply.contains("Nghỉ không hưởng lương"));

        // Chốt Kiểm Chứng 4: vì chạm biên LEAVE_BALANCE == 0 (sealedAtPass == 2), orchestrator KHÔNG cắt non ở step 0 mà gọi LLM lượt 2 để tổng hợp 3 tầng!
        verify(onlineClient, times(2)).generateWithTools(anyString(), anyList(), anyList());

        // B. Kiểm chứng Offline qua PolicyChatService: vẫn hội tụ đủ 2 nhịp trên TurnDraftBoard và đính kèm hướng dẫn CREATE_LEAVE_REQUEST
        AuthenticatedUserService authSvc = mock(AuthenticatedUserService.class);
        when(authSvc.getCurrentUser()).thenReturn(employee);
        PolicyChatService offlineChatService = new PolicyChatService(
                null, (ChatModelClient) null, null, authSvc, executor);
        ReflectionTestUtils.setField(offlineChatService, "situationalContextResolver", situationalResolver);
        ReflectionTestUtils.setField(offlineChatService, "actionRegistry", actionRegistry);
        ReflectionTestUtils.setField(offlineChatService, "dataScopeService", dataScopeService);

        ChatRequest offlineReq = new ChatRequest();
        offlineReq.setMessage(boundaryMsg);
        ChatResponse offlineResp = offlineChatService.chat(offlineReq);

        assertFalse(offlineResp.isFallback());
        assertTrue(offlineResp.getReply().contains("0 ngày"));
        assertTrue(offlineResp.getReply().contains("CREATE_LEAVE_REQUEST"),
                "Luồng Offline cũng phải nhận được gợi ý CREATE_LEAVE_REQUEST từ Nhịp 2: " + offlineResp.getReply());
        assertTrue(offlineResp.getReply().contains("Nghỉ không hưởng lương"));
    }

    @Test
    @DisplayName("4. Câu ghép 4 mệnh đề: Danh bạ công vụ (DIRECT Fast Seal Pass 1) + Chặn quyền RBAC (Safety Bypass Pass 1) + Chạm biên Phép = 0 (Pass 2) + Quy chế nối tiếp đại từ chỉ định (Pass 2)")
    void compoundMultiSlotSelectivePass1FastSealAndPass2Enrichment() {
        entityMemory.appendTurnToCache(
                employee.getId(),
                "Thời gian linh hoạt đầu giờ khi chấm công là bao lâu?",
                "Theo [VĂN BẢN: \"Quy chế chấm công 2026\" | HIỆU LỰC: 01/11/2026], thời gian linh hoạt đầu giờ là 15 phút đầu ca."
        );

        String compoundMsg = "Cho xin email của Nguyễn Minh Anh, lương của Nguyễn Minh Anh, tuần sau muốn nghỉ mà phép năm còn 0 ngày và nếu sau 15 phút này chưa điểm danh thì sao?";
        TurnDraftBoard board = new TurnDraftBoard(compoundMsg, InquiryResolutionMode.SITUATIONAL_MODE);

        // Ô 0: Danh bạ công vụ PUBLIC (email) -> không chạm biên -> PHẢI Fast Seal ngay ở Nhịp 1, KHÔNG bị nhiễm ActionGuidance của các mệnh đề sau!
        DraftSlot slotDirectory = board.openSlot("c-dir", 0, DraftSlot.SlotDomainType.DATABASE_QUERY, "USER", "email của Nguyễn Minh Anh");
        // Ô 1: Lương của người khác -> UNAUTHORIZED_FULL -> PHẢI Fast Seal ngay ở Nhịp 1 (Safety Bypass Zero-Oracle)
        DraftSlot slotUnauth = board.openSlot("c-unauth", 1, DraftSlot.SlotDomainType.DATABASE_QUERY, "PAYROLL", "lương của Nguyễn Minh Anh");
        // Ô 2: Phép năm còn 0 ngày -> chạm biên LEAVE_BALANCE_ZERO -> giữ sang Nhịp 2 để bồi CREATE_LEAVE_REQUEST
        DraftSlot slotZeroLeave = board.openSlot("c-leave", 2, DraftSlot.SlotDomainType.DATABASE_QUERY, "LEAVE", "tuần sau muốn nghỉ mà phép năm còn 0 ngày");
        // Ô 3: Quy chế nối tiếp đại từ "15 phút này" -> requiresContextualPolicyEnrichment -> giữ sang Nhịp 2 để nối chủ đề lượt 1 + bồi CREATE_ATTENDANCE_EXPLANATION
        DraftSlot slotPolicy = board.openSlot("c-policy", 3, DraftSlot.SlotDomainType.POLICY_RAG, "POLICY", "nếu sau 15 phút này chưa điểm danh thì sao");

        board.runTwoPassConvergenceLoop(
                slot -> {
                    if (slot == slotDirectory) {
                        var b = situationalResolver.detectBoundaryState("USER", null, "- **Email công vụ:** ceo@demo.local", compoundMsg, slot.getRawQuery());
                        slot.fillPrimaryEvidence(
                                StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                                "- **Email công vụ:** ceo@demo.local",
                                null,
                                b.hitBoundaryState(),
                                b.signalCode(),
                                false
                        );
                    } else if (slot == slotUnauth) {
                        slot.fillPrimaryEvidence(
                                StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL,
                                "Bạn không có quyền truy cập thông tin lương ngoài phạm vi được cấp phép.",
                                null,
                                false,
                                null,
                                false
                        );
                    } else if (slot == slotZeroLeave) {
                        String leaveAns = "- **Số ngày phép còn lại:** 0 ngày";
                        var b = situationalResolver.detectBoundaryState("LEAVE", null, leaveAns, compoundMsg, slot.getRawQuery());
                        slot.fillPrimaryEvidence(
                                StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                                leaveAns,
                                null,
                                b.hitBoundaryState(),
                                b.signalCode(),
                                false
                        );
                    } else if (slot == slotPolicy) {
                        slot.fillPrimaryEvidence(
                                StructuredTemplateRenderer.BlockOutcome.EMPTY_RESULT,
                                "",
                                null,
                                false,
                                SituationalContextResolver.SIGNAL_SITUATIONAL_POLICY,
                                true
                        );
                    }
                },
                unsealedSlot -> {
                    if (unsealedSlot == slotDirectory || unsealedSlot == slotUnauth) {
                        fail("Ô danh bạ không chạm biên và ô UNAUTHORIZED_FULL phải Fast Seal ở Nhịp 1, không được lọt sang Nhịp 2: " + unsealedSlot.getSlotId());
                    }
                    if (unsealedSlot == slotZeroLeave) {
                        situationalResolver.enrichAndSealSlotAtPass2(unsealedSlot, employee, slotZeroLeave.getRawQuery());
                    } else if (unsealedSlot == slotPolicy) {
                        var ctxRes = situationalResolver.resolveContextualPolicyQuery(
                                slotPolicy.getRawQuery(), compoundMsg, employee.getId(), entityMemory);
                        var actRes = situationalResolver.resolveAuthorizedActionSupport(
                                employee,
                                "POLICY",
                                SituationalContextResolver.SIGNAL_SITUATIONAL_POLICY,
                                slotPolicy.getRawQuery() + " " + ctxRes.resolvedQuery(),
                                "Điều 4: Quá 15 phút thời gian linh hoạt đầu giờ chưa điểm danh tính là đi muộn."
                        );
                        unsealedSlot.enrichAndSealAtPass2(
                                ctxRes.resolvedQuery(),
                                "Điều 4: Quá 15 phút thời gian linh hoạt đầu giờ chưa điểm danh tính là đi muộn.",
                                actRes.matchedActionCodes(),
                                actRes.formattedGuidance(),
                                "CONTEXTUAL_CARRY_OVER_PASS_2"
                        );
                    }
                }
        );

        assertTrue(board.allSlotsSealed());
        assertEquals(2, board.getExecutedPasses());
        assertTrue(board.requiresGroundedReasoningSynthesis());

        // Kiểm chứng Ô 0 (Danh bạ): Fast Seal ở Nhịp 1, hoàn toàn sạch, không bị đính kèm nhầm ActionContract của mệnh đề khác
        assertEquals(1, slotDirectory.getSealedAtPass());
        assertEquals("DIRECT_FAST_SEAL_PASS_1", slotDirectory.getSealReason());
        assertNull(slotDirectory.getActionSupportGuidance());
        assertTrue(slotDirectory.getMatchedActionCodes().isEmpty());

        // Kiểm chứng Ô 1 (Chặn quyền): Fast Seal ở Nhịp 1 (Zero-Oracle)
        assertEquals(1, slotUnauth.getSealedAtPass());
        assertEquals("SAFETY_BYPASS_FAST_SEAL_PASS_1", slotUnauth.getSealReason());
        assertNull(slotUnauth.getActionSupportGuidance());

        // Kiểm chứng Ô 2 (Chạm biên phép = 0): Hội tụ ở Nhịp 2 với CREATE_LEAVE_REQUEST
        assertEquals(2, slotZeroLeave.getSealedAtPass());
        assertEquals("BOUNDARY_STATE_CONVERGED_PASS_2", slotZeroLeave.getSealReason());
        assertTrue(slotZeroLeave.getMatchedActionCodes().contains("CREATE_LEAVE_REQUEST"));
        assertTrue(slotZeroLeave.composeFinalSlotText().contains("Nghỉ không hưởng lương"));

        // Kiểm chứng Ô 3 (Quy chế nối tiếp): Hội tụ ở Nhịp 2 với ngữ cảnh lượt 1 + CREATE_ATTENDANCE_EXPLANATION
        assertEquals(2, slotPolicy.getSealedAtPass());
        assertEquals("CONTEXTUAL_CARRY_OVER_PASS_2", slotPolicy.getSealReason());
        assertTrue(slotPolicy.getResolvedContextualQuery().toLowerCase().contains("thời gian linh hoạt đầu giờ"));
        assertTrue(slotPolicy.getMatchedActionCodes().contains("CREATE_ATTENDANCE_EXPLANATION"));
    }
}
