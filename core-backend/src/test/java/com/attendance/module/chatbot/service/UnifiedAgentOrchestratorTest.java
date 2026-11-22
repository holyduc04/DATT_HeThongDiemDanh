package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.*;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.tool.*;
import com.attendance.module.chatbot.model.ChatbotActionJob;
import com.attendance.module.chatbot.repository.ChatbotActionJobRepository;
import com.attendance.module.chatbot.service.client.*;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class UnifiedAgentOrchestratorTest {

    private User regularUser;
    private DataScopeService dataScopeService;
    private QueryPlanExecutor queryPlanExecutor;
    private PolicyEmbeddingService embeddingService;
    private PolicyRepository policyRepository;
    private ActionRegistry actionRegistry;
    private GenericActionOrchestrator actionOrchestrator;
    private ChatbotToolRegistry toolRegistry;
    private UnifiedAgentOrchestrator agentOrchestrator;
    private ChatModelClient chatClient;

    @BeforeEach
    void setUp() {
        Department dept = Department.builder().id(10L).departmentName("Phòng Kỹ thuật").build();
        regularUser = User.builder()
                .id(5L)
                .fullName("Trần Nhân Viên")
                .email("nv@congty.com")
                .role("ROLE_EMPLOYEE")
                .departmentEntity(dept)
                .build();

        dataScopeService = mock(DataScopeService.class);
        queryPlanExecutor = mock(QueryPlanExecutor.class);
        embeddingService = mock(PolicyEmbeddingService.class);
        policyRepository = mock(PolicyRepository.class);
        actionOrchestrator = mock(GenericActionOrchestrator.class);
        chatClient = mock(ChatModelClient.class);
        when(chatClient.isAvailable()).thenReturn(true);

        ActionContract leaveContract = new ActionContract() {
            @Override
            public String getActionCode() { return "CREATE_LEAVE_REQUEST"; }
            @Override
            public String getTitle() { return "Đơn xin nghỉ phép"; }
            @Override
            public List<String> getRequiredSlots() { return List.of("startDate", "endDate"); }
        };
        ActionContract adminPolicyContract = new ActionContract() {
            @Override
            public String getActionCode() { return "ACTIVATE_POLICY_REQUEST"; }
            @Override
            public String getRequiredPermission() { return "policy:manage"; }
            @Override
            public String getTitle() { return "Kích hoạt quy chế"; }
            @Override
            public List<String> getRequiredSlots() { return List.of("policyCode"); }
        };
        actionRegistry = new ActionRegistry(List.of(leaveContract, adminPolicyContract));

        StructuredQueryTool queryTool = new StructuredQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(queryTool, "queryPlanExecutor", queryPlanExecutor);

        PolicySearchTool policyTool = new PolicySearchTool();
        ReflectionTestUtils.setField(policyTool, "embeddingService", embeddingService);
        ReflectionTestUtils.setField(policyTool, "policyRepository", policyRepository);

        ActionManagementTool actionTool = new ActionManagementTool();
        ReflectionTestUtils.setField(actionTool, "actionRegistry", actionRegistry);
        ReflectionTestUtils.setField(actionTool, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(actionTool, "actionOrchestrator", actionOrchestrator);

        toolRegistry = new ChatbotToolRegistry(List.of(queryTool, policyTool, actionTool));
        agentOrchestrator = new UnifiedAgentOrchestrator(toolRegistry);
        agentOrchestrator.setOverrideChatClient(chatClient);
        ReflectionTestUtils.setField(agentOrchestrator, "conversationEntityMemory", new ConversationEntityMemory());
    }

    @Test
    @DisplayName("1. Multi-tool call: gọi song song Query + Policy RAG và thu thập sources qua side-channel")
    void executesParallelToolsAndSynthesizesGroundedReply() {
        when(queryPlanExecutor.execute(anyString(), eq(regularUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(
                        null, Set.of(5L), Set.of(5L), Set.of(),
                        "Hôm nay bạn không có ca làm việc (ngày nghỉ theo lịch)."
                ));
        Policy policy = Policy.builder()
                .id(1L).title("Quy chế mới").effectiveFrom(LocalDate.of(2026, 11, 5)).build();
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(policy));
        when(embeddingService.searchRelevantChunks(eq("phạt đi muộn"), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(new PolicyEmbeddingService.ScoredChunk(
                        10L, 1L, "Điều 4", "Xử lý vi phạm", "Đi muộn quá 15 phút phạt 150.000 VNĐ", 0.92)));

        when(chatClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("c1", "execute_structured_query", Map.of("question", "lịch làm việc hôm nay của tôi")),
                        new ToolCall("c2", "search_policy", Map.of("query", "phạt đi muộn"))
                )))
                .thenReturn(new ModelTurnResult(
                        "Hôm nay bạn không có ca làm việc nên không bị phạt. Lưu ý theo Quy chế mới (05/11/2026), mức phạt đi muộn quá 15 phút là 150.000 VNĐ, không phải 200k.",
                        List.of()
                ));

        Optional<ChatResponse> resp = agentOrchestrator.runLoop(
                "nay tôi đi muộn, có bị phạt 200k không?", regularUser, Set.of(1L), null);

        assertTrue(resp.isPresent());
        assertTrue(resp.get().getReply().contains("150.000 VNĐ"));
        assertEquals(1, resp.get().getSources().size());
        assertEquals("Quy chế mới", resp.get().getSources().get(0).getPolicyTitle());
    }

    @Test
    @DisplayName("2. RBAC 2 lớp: ẩn action không có quyền khỏi ToolSpec và chặn lại nếu cố gọi lậu")
    void enforcesTwoLayerRbacOnActionTool() {
        when(dataScopeService.canAccessUser(5L, "policy:manage")).thenReturn(false);

        List<ToolSpec> specs = toolRegistry.getSpecsForUser(regularUser);
        ToolSpec actionSpec = specs.stream().filter(s -> "manage_action".equals(s.name())).findFirst().orElseThrow();
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) actionSpec.parametersSchema().get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> actionCodeSchema = (Map<String, Object>) props.get("actionCode");
        @SuppressWarnings("unchecked")
        List<String> enumCodes = (List<String>) actionCodeSchema.get("enum");

        assertTrue(enumCodes.contains("CREATE_LEAVE_REQUEST"));
        assertFalse(enumCodes.contains("ACTIVATE_POLICY_REQUEST"), "Phải ẩn action admin khỏi schema user thường");

        // Lớp 2: nếu bị gọi lậu trực tiếp vẫn phải chặn UNAUTHORIZED_ACTION
        ToolExecutionContext ctx = new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(), null);
        String blocked = toolRegistry.execute("manage_action", ctx,
                Map.of("actionCode", "ACTIVATE_POLICY_REQUEST", "userUtterance", "kích hoạt"));
        assertTrue(blocked.startsWith("UNAUTHORIZED_ACTION"), blocked);
        verifyNoInteractions(actionOrchestrator);
    }

    @Test
    @DisplayName("3. Action chưa hỗ trợ & Loop Guard MAX_STEPS=5")
    void rejectsUnsupportedActionAndStopsInfiniteToolLoop() {
        ToolExecutionContext ctx = new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(), null);
        String unsupported = toolRegistry.execute("manage_action", ctx,
                Map.of("actionCode", "CREATE_SHIFT_REGISTRATION", "userUtterance", "đăng ký lịch làm"));
        assertTrue(unsupported.startsWith("UNSUPPORTED_ACTION"), unsupported);

        when(queryPlanExecutor.execute(anyString(), eq(regularUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(null, Set.of(), Set.of(), Set.of(), "Không có dữ liệu"));
        when(chatClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(
                        new ToolCall("loop1", "execute_structured_query", Map.of("question", "test"))
                )));

        Optional<ChatResponse> resp = agentOrchestrator.runLoop("test loop", regularUser, Set.of(), null);
        assertTrue(resp.isPresent());
        verify(chatClient, times(5)).generateWithTools(anyString(), anyList(), anyList());
    }

    @Test
    @DisplayName("4. Plug-and-Play ActionContract + ActionExecutionPort + Event hậu xử lý (không cần ActionType enum)")
    void executesPlugAndPlayContractWithoutEnumAndPublishesCompletedEvent() {
        AtomicBoolean executed = new AtomicBoolean(false);
        ActionContract equipmentContract = new EquipmentAdapter(executed);
        ActionRegistry dynamicRegistry = new ActionRegistry(List.of(equipmentContract));
        assertTrue(dynamicRegistry.supports("CREATE_EQUIPMENT_REQUEST"));

        ChatbotActionJobRepository jobRepo = mock(ChatbotActionJobRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);

        ChatbotActionJob job = ChatbotActionJob.builder()
                .id(99L)
                .userId(5L)
                .actionType("CREATE_EQUIPMENT_REQUEST")
                .payload("{\"item\":\"Monitor 27\\\"\"}")
                .status("PENDING")
                .retryCount(0)
                .maxRetries(3)
                .build();
        when(jobRepo.findById(99L)).thenReturn(Optional.of(job));
        when(userRepo.findById(5L)).thenReturn(Optional.of(regularUser));

        ChatbotActionExecutionWorker worker = new ChatbotActionExecutionWorker(
                jobRepo, userRepo, null, new ObjectMapper(), null, null
        );
        ReflectionTestUtils.setField(worker, "actionRegistry", dynamicRegistry);
        ReflectionTestUtils.setField(worker, "eventPublisher", publisher);

        worker.executeJobAsync(99L);

        assertTrue(executed.get(), "Phải thực thi qua ActionExecutionPort");
        assertEquals("COMPLETED", job.getStatus());
        assertEquals(777L, job.getResultId());
        verify(publisher).publishEvent(any(ChatbotActionCompletedEvent.class));
    }

    @Test
    @DisplayName("5. Model không gọi Tool nào -> trả Optional.empty() để fallback về Offline Core (chống bịa)")
    void returnsEmptyWhenModelSkipsToolsWithoutGrounding() {
        when(chatClient.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult("Tôi đoán mức phạt là 200.000 VNĐ.", List.of()));

        Optional<ChatResponse> resp = agentOrchestrator.runLoop(
                "Hôm nay đi muộn có bị phạt 200k không?", regularUser, Set.of(1L), null);

        assertTrue(resp.isEmpty(), "Phải trả Optional.empty() khi Model không gọi tool nào để Gateway fallback về Offline Core");
    }

    @Test
    @DisplayName("6. ActionManagementTool: seed actionCode khi utterance chỉ có slot + thông điệp fallback tiếng Việt sạch + null-safe args")
    void seedsActionCodeOnBareSlotUtteranceAndSanitizesFallbackText() {
        ToolExecutionContext ctx = new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(), null);

        when(actionOrchestrator.orchestrate(eq("ngày mai"), eq(regularUser), any())).thenReturn(Optional.empty());
        when(actionOrchestrator.orchestrate(eq("Đơn xin nghỉ phép: ngày mai"), eq(regularUser), any()))
                .thenReturn(Optional.of(ChatResponse.builder().reply("Bạn dự kiến nghỉ đến ngày nào?").build()));

        String reply = toolRegistry.execute("manage_action", ctx,
                Map.of("actionCode", "CREATE_LEAVE_REQUEST", "userUtterance", "ngày mai"));
        assertEquals("Bạn dự kiến nghỉ đến ngày nào?", reply);

        // Unsupported action: tool trả prefix kỹ thuật cho LLM nhưng CanonicalTurnBundle lưu tiếng Việt sạch
        ToolExecutionContext unsupportedCtx = new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(), null);
        String toolRaw = toolRegistry.execute("manage_action", unsupportedCtx,
                Map.of("actionCode", "UNKNOWN_REQUEST", "userUtterance", "tạo đơn lạ"));
        assertTrue(toolRaw.startsWith("UNSUPPORTED_ACTION"));
        String canonicalReply = unsupportedCtx.toCanonicalTurnBundle().canonicalReply();
        assertNotNull(canonicalReply);
        assertFalse(canonicalReply.contains("UNSUPPORTED_ACTION"), "CanonicalReply gửi người dùng không được chứa mã kỹ thuật: " + canonicalReply);

        // Null-safe arguments trên cả 3 tools
        assertDoesNotThrow(() -> toolRegistry.execute("manage_action", new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(), null), null));
        assertDoesNotThrow(() -> toolRegistry.execute("search_policy", new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(), null), null));
        assertDoesNotThrow(() -> toolRegistry.execute("execute_structured_query", new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(), null), null));
    }

    @Test
    @DisplayName("7. ToolExecutionContext: khử trùng lặp SourceItem khi search_policy được gọi nhiều lần")
    void deduplicatesSourcesAcrossRepeatedPolicyToolCalls() {
        ToolExecutionContext ctx = new ToolExecutionContext(regularUser, LocalDate.now(), Set.of(1L), null);
        ChatResponse.SourceItem s1 = ChatResponse.SourceItem.builder()
                .policyId(1L).policyTitle("Quy chế chấm công").sectionCode("Đ4").sectionTitle("Xử lý vi phạm").build();
        ChatResponse.SourceItem s1Dup = ChatResponse.SourceItem.builder()
                .policyId(1L).policyTitle("Quy chế chấm công").sectionCode("Đ4").sectionTitle("Xử lý vi phạm").build();
        ChatResponse.SourceItem s2 = ChatResponse.SourceItem.builder()
                .policyId(1L).policyTitle("Quy chế chấm công").sectionCode("Đ5").sectionTitle("Nghỉ phép").build();

        ctx.addSources(List.of(s1, s2));
        ctx.addSources(List.of(s1Dup));

        assertEquals(2, ctx.toCanonicalTurnBundle().sources().size());
    }

    private static final class EquipmentAdapter implements ActionContract, ActionExecutionPort {
        private final AtomicBoolean executed;
        private EquipmentAdapter(AtomicBoolean executed) { this.executed = executed; }

        @Override public String getActionCode() { return "CREATE_EQUIPMENT_REQUEST"; }
        @Override public String getTitle() { return "Đơn xin cấp thiết bị"; }
        @Override public List<String> getRequiredSlots() { return List.of("item"); }
        @Override public Long execute(User actor, Map<String, Object> payload) {
            executed.set(true);
            return 777L;
        }
    }
}
