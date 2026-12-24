package com.attendance.module.chatbot.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.meta.GenericApiActionExecutor;
import com.attendance.module.chatbot.engine.meta.PendingApiDraftStore;
import com.attendance.module.chatbot.engine.meta.ProposeApiActionTool;
import com.attendance.module.chatbot.engine.tool.ChatbotQuerySupport;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.LeaveQueryTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.model.ChatbotActionJob;
import com.attendance.module.chatbot.repository.ChatbotActionJobRepository;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ChatbotMultiTurnActionFlowTest {

    private User buildUser(Long id) {
        return User.builder()
                .id(id)
                .fullName("Đặng Hồng Nhung")
                .email("nhung.dh@demo.local")
                .role("ROLE_EMPLOYEE")
                .build();
    }

    private UnifiedAgentOrchestrator buildOrchestrator(
            ChatbotToolRegistry registry,
            ChatModelClient llm,
            ConversationEntityMemory memory,
            ChatbotActionJobRepository jobRepo) {
        ChatModelClientFactory factory = mock(ChatModelClientFactory.class);
        when(factory.getClient()).thenReturn(llm);
        UnifiedAgentOrchestrator orchestrator = new UnifiedAgentOrchestrator(registry);
        ReflectionTestUtils.setField(orchestrator, "chatModelClientFactory", factory);
        ReflectionTestUtils.setField(orchestrator, "conversationEntityMemory", memory);
        if (jobRepo != null) {
            ReflectionTestUtils.setField(orchestrator, "chatbotActionJobRepository", jobRepo);
        }
        return orchestrator;
    }

    private List<ToolSpec> standardLeaveToolSpecs() {
        return List.of(
                new ToolSpec("query_schedule", "Tra lịch", Map.of("type", "object")),
                new ToolSpec("query_leave", "Tra phép", Map.of("type", "object")),
                new ToolSpec(ProposeApiActionTool.TOOL_NAME, "Đề xuất API", Map.of("type", "object"))
        );
    }

    @Test
    @DisplayName("Multi-turn xác nhận: lượt 1 đã precheck 2027-01-15 -> lượt 2 user gõ 'xác nhận' không bị PLAN_GUARD chặn lặp vô tận")
    void multiTurnConfirmationInheritsPrecheckStateAndCreatesDraftImmediately() {
        User user = buildUser(19L);
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-loop-fix");

        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user)).thenReturn(standardLeaveToolSpecs());

        // Giả lập lượt 1 đã chạy xong query_schedule + query_leave cho 2027-01-15 (được persist trong focus_json)
        memory.recordPrecheckState(19L, Set.of("query_schedule", "query_leave"), "2027-01-15");

        // Lượt 2: user nhắn "xác nhận" -> LLM gọi ngay propose_api_action ở step=0
        ToolCall proposeCall = new ToolCall("tc-1", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "việc gia đình")
        ));
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(proposeCall)))
                .thenReturn(new ModelTurnResult("Đã tạo thẻ xác nhận đơn xin nghỉ ngày 15/01/2027.", List.of()));

        when(registry.execute(eq(ProposeApiActionTool.TOOL_NAME), any(ToolExecutionContext.class), any()))
                .thenAnswer(inv -> {
                    ToolExecutionContext ctx = inv.getArgument(1);
                    ChatResponse.ActionDraft draft = ChatResponse.ActionDraft.builder()
                            .actionType("create_leave_request")
                            .title("Đơn xin nghỉ phép")
                            .payload(Map.of("draftId", "draft-2027-01-15"))
                            .build();
                    ctx.setActionEnvelope(new ActionStateEnvelope(
                            "META_API_ACTION", "Đơn xin nghỉ phép", "READY_TO_SUBMIT",
                            draft, List.of(), List.of(), "Đã chuẩn bị thẻ xác nhận."));
                    return "DRAFT_READY: draft-2027-01-15";
                });

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, memory, null);
        var respOpt = orchestrator.runLoop("xác nhận", user, Set.of(), null);

        assertThat(respOpt).isPresent();
        assertThat(respOpt.get().getActionDraft()).isNotNull();
        assertThat(respOpt.get().getActionDraft().getPayload()).containsEntry("draftId", "draft-2027-01-15");
        verify(registry, times(1)).execute(eq(ProposeApiActionTool.TOOL_NAME), any(), any());
    }

    @Test
    @DisplayName("Đổi ngày mục tiêu (2026-12-24 -> 2027-01-15): tự reset precheck cũ và PLAN_GUARD bắt buộc kiểm tra lại query_leave cho ngày mới")
    void switchingTargetDateInvalidatesOldPrecheckAndTriggersPlanGuard() {
        User user = buildUser(19L);
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-switch-date");

        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user)).thenReturn(standardLeaveToolSpecs());

        // Lượt cũ đã precheck ngày 2026-12-24
        memory.recordPrecheckState(19L, Set.of("query_schedule", "query_leave"), "2026-12-24");

        // Lượt mới: user đổi sang 2027-01-15 -> LLM mới gọi query_schedule(2027-01-15) mà QUÊN gọi query_leave, nhảy thẳng sang propose_api_action
        ToolCall schedNewDate = new ToolCall("tc-s", "query_schedule", Map.of("self", true, "startDate", "2027-01-15", "endDate", "2027-01-15"));
        ToolCall prematurePropose = new ToolCall("tc-p", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "việc gia đình")
        ));
        when(registry.execute(eq("query_schedule"), any(), any())).thenReturn("{\"status\":\"OK\"}");
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(schedNewDate)))
                .thenReturn(new ModelTurnResult(null, List.of(prematurePropose)))
                .thenReturn(new ModelTurnResult("Cần kiểm tra quỹ phép năm 2027 trước.", List.of()));

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, memory, null);
        orchestrator.runLoop("tạo đơn ngày 15/01/2027", user, Set.of(), null);

        // propose_api_action KHÔNG được thực thi vì query_leave của 2026-12-24 đã bị reset khi đổi sang 2027-01-15
        verify(registry, never()).execute(eq(ProposeApiActionTool.TOOL_NAME), any(), any());
        var snap = memory.getSnapshot(19L).orElseThrow();
        assertThat(snap.precheckTargetDate()).isEqualTo("2027-01-15");
        assertThat(snap.completedReadTools()).containsExactly("query_schedule");
    }

    @Test
    @DisplayName("GenericApiActionExecutor: khi API trả HTTP 400 -> GIỮ NGUYÊN draft, lưu ChatbotActionJob(FAILED) và nạp đúng lỗi vào lượt chat sau")
    void failedExecutionKeepsDraftPersistsFailedJobAndInjectsErrorIntoNextTurn() {
        User user = buildUser(19L);
        PendingApiDraftStore draftStore = new PendingApiDraftStore();
        ChatbotActionJobRepository jobRepo = mock(ChatbotActionJobRepository.class);
        RestTemplate restTemplate = mock(RestTemplate.class);
        ObjectMapper om = new ObjectMapper();

        GenericApiActionExecutor executor = new GenericApiActionExecutor(draftStore, jobRepo, om);
        ReflectionTestUtils.setField(executor, "restTemplate", restTemplate);

        var draft = draftStore.save(19L, "create_leave_request", "Đơn xin nghỉ phép",
                "POST", "/api/v1/leaves/submit-leave", false, Map.of("startDate", "2026-12-24"));

        String errBody = "{\"message\":\"Phòng ban đã xác nhận kỳ công; cần mở lại xác nhận trước khi nộp đơn\"}";
        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.BAD_REQUEST, "Bad Request", HttpHeaders.EMPTY, errBody.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));

        assertThatThrownBy(() -> executor.executeDraft(draft.draftId(), user, "Bearer test"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Phòng ban đã xác nhận kỳ công");

        // 1. Draft KHÔNG bị xóa khi lỗi 400
        assertThat(draftStore.findForUser(draft.draftId(), 19L)).isPresent();

        // 2. Lưu ChatbotActionJob trạng thái FAILED với đúng errorMessage và trackingId khác null
        ArgumentCaptor<ChatbotActionJob> jobCaptor = ArgumentCaptor.forClass(ChatbotActionJob.class);
        verify(jobRepo).save(jobCaptor.capture());
        ChatbotActionJob savedFailedJob = jobCaptor.getValue();
        assertThat(savedFailedJob.getStatus()).isEqualTo("FAILED");
        assertThat(savedFailedJob.getTrackingId()).isNotBlank();
        assertThat(savedFailedJob.getErrorMessage()).contains("Phòng ban đã xác nhận kỳ công");

        // 3. Lượt chat kế tiếp ("đơn thất bại rồi"): Orchestrator phải nạp lỗi FAILED thật từ DB vào systemInstruction
        when(jobRepo.findFirstByUserIdOrderByCreatedAtDesc(19L)).thenReturn(Optional.of(savedFailedJob));
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user)).thenReturn(standardLeaveToolSpecs());
        ArgumentCaptor<String> sysPromptCaptor = ArgumentCaptor.forClass(String.class);
        when(llm.generateWithTools(sysPromptCaptor.capture(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult("Đơn thất bại vì phòng ban đã xác nhận kỳ công.", List.of()));

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, new ConversationEntityMemory(), jobRepo);
        orchestrator.runLoop("đơn thất bại rồi", user, Set.of(), null);
        assertThat(sysPromptCaptor.getValue())
                .contains("THẤT BẠI")
                .contains("Phòng ban đã xác nhận kỳ công");
    }

    @Test
    @DisplayName("GenericApiActionExecutor: HTTP 200 mới xóa draft (chống replay) và chặn user khác chiếm draft")
    void successfulExecutionConsumesDraftAndBlocksReplayAndCrossUserAccess() {
        User owner = buildUser(19L);
        User attacker = buildUser(99L);
        PendingApiDraftStore draftStore = new PendingApiDraftStore();
        ChatbotActionJobRepository jobRepo = mock(ChatbotActionJobRepository.class);
        RestTemplate restTemplate = mock(RestTemplate.class);
        ObjectMapper om = new ObjectMapper();

        GenericApiActionExecutor executor = new GenericApiActionExecutor(draftStore, jobRepo, om);
        ReflectionTestUtils.setField(executor, "restTemplate", restTemplate);

        var draft = draftStore.save(19L, "create_leave_request", "Đơn xin nghỉ phép",
                "POST", "/api/v1/leaves/submit-leave", false, Map.of("startDate", "2027-01-15"));

        // 1. User khác cố thực thi draft -> bị chặn và KHÔNG xóa draft của owner
        assertThatThrownBy(() -> executor.executeDraft(draft.draftId(), attacker, "Bearer bad"))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(draftStore.findForUser(draft.draftId(), 19L)).isPresent();

        // 2. Owner thực thi thành công 200 -> lưu COMPLETED và xóa draft
        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"message\":\"Gửi đơn thành công\"}"));
        when(jobRepo.save(any(ChatbotActionJob.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatbotActionJob completed = executor.executeDraft(draft.draftId(), owner, "Bearer ok");
        assertThat(completed.getStatus()).isEqualTo("COMPLETED");
        assertThat(completed.getTrackingId()).isNotBlank();
        assertThat(draftStore.findForUser(draft.draftId(), 19L)).isEmpty();

        // 3. Bấm lại lần 2 sau khi đã thành công -> chặn replay
        assertThatThrownBy(() -> executor.executeDraft(draft.draftId(), owner, "Bearer ok"))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    @DisplayName("LeaveQueryTool: lọc đúng theo khoảng ngày 2027 (không lẫn đơn 16/12/2026) và bỏ qua year không hợp lệ (1999)")
    void leaveQueryToolFiltersRequestsByDateRangeAndValidatesYearBounds() {
        ChatbotQuerySupport support = mock(ChatbotQuerySupport.class);
        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        EmployeeRequestRepository reqRepo = mock(EmployeeRequestRepository.class);
        LeaveQueryTool tool = new LeaveQueryTool(support);
        ReflectionTestUtils.setField(tool, "annualLeaveService", annualLeaveService);
        ReflectionTestUtils.setField(tool, "employeeRequestRepository", reqRepo);

        User user = buildUser(19L);
        EmployeeRequest oldDecReq = EmployeeRequest.builder()
                .id(115L).user(user).requestType(EmployeeRequestType.LEAVE).status(ApprovalStatus.PENDING)
                .startDate(Date.valueOf("2026-12-16")).endDate(Date.valueOf("2026-12-16"))
                .reason("việc cá nhân").payloadJson("{\"type\":\"Nghỉ không hưởng lương\"}").build();

        when(support.parsePositiveInt(1999)).thenReturn(1999); // year ngoài [2000..2100] -> phải rơi về startDate.getYear() = 2027
        when(support.parseDate("2027-01-01", null)).thenReturn(LocalDate.of(2027, 1, 1));
        when(support.parseDate("2027-01-31", LocalDate.of(2027, 1, 1))).thenReturn(LocalDate.of(2027, 1, 31));
        when(support.resolveTarget(any(), eq(user), eq("leave:read")))
                .thenReturn(new ChatbotQuerySupport.TargetResolution("OK", null, user, null, null, null, null));
        when(support.buildUserBrief(user)).thenReturn(Map.of("id", 19L));
        when(support.toJson(any())).thenAnswer(inv -> new ObjectMapper().writeValueAsString(inv.getArgument(0)));
        when(annualLeaveService.balance(19L, 2027)).thenReturn(new AnnualLeaveService.Balance(2027, 0, 12, 0, 0, 0, 12));
        when(reqRepo.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(anyList(), eq(19L))).thenReturn(List.of(oldDecReq));

        ToolExecutionContext ctx = new ToolExecutionContext(user, LocalDate.of(2026, 12, 24), Set.of(), null);
        String json = tool.execute(ctx, Map.of("self", true, "year", 1999, "startDate", "2027-01-01", "endDate", "2027-01-31"));

        verify(annualLeaveService).balance(19L, 2027);
        assertThat(json).contains("\"year\":2027");
        assertThat(json).contains("\"requests\":[]");
        assertThat(json).doesNotContain("2026-12-16");
    }

    @Test
    @DisplayName("Backward compatibility: focus_json cũ trong MySQL không có completedReadTools/precheckTargetDate vẫn deserialize không lỗi")
    void legacyFocusJsonWithoutPrecheckFieldsDeserializesCleanly() throws Exception {
        String legacyJson = """
                {
                  "resolvedUsers": [],
                  "resolvedDepartment": null,
                  "resolvedBranch": null,
                  "projections": ["LEAVE.balance"],
                  "updatedAt": "2026-12-23T12:00:00Z",
                  "resolvedEntities": {},
                  "contextGraph": null
                }
                """;
        ObjectMapper om = new ObjectMapper().registerModule(new JavaTimeModule());
        ConversationEntityMemory.TurnSnapshot snap = om.readValue(legacyJson, ConversationEntityMemory.TurnSnapshot.class);
        assertThat(snap.completedReadTools()).isEmpty();
        assertThat(snap.precheckTargetDate()).isNull();
        assertThat(snap.projections()).containsExactly("LEAVE.balance");
    }

    @Test
    @DisplayName("Bảo mật PLAN_GUARD: lượt cũ precheck 2026-12-24 -> lượt mới LLM nhảy thẳng propose_api_action(2027-01-15) KHÔNG qua Read Tool phải bị chặn cứng")
    void directProposeOnDifferentDateWithoutReadToolIsBlockedByPlanGuard() {
        User user = buildUser(19L);
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-direct-propose-diff-date");

        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user)).thenReturn(standardLeaveToolSpecs());

        // Lượt cũ đã precheck đủ cho 2026-12-24
        memory.recordPrecheckState(19L, Set.of("query_schedule", "query_leave"), "2026-12-24");

        // Lượt mới: LLM bỏ qua Read Tool, nhảy thẳng propose_api_action cho 2027-01-15
        ToolCall directPropose = new ToolCall("tc-bypass", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "việc gia đình")
        ));
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(directPropose)))
                .thenReturn(new ModelTurnResult("Cần kiểm tra lịch và quỹ phép ngày 15/01/2027 trước.", List.of()));

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, memory, null);
        var respOpt = orchestrator.runLoop("tạo đơn 15/01/2027", user, Set.of(), null);

        verify(registry, never()).execute(eq(ProposeApiActionTool.TOOL_NAME), any(), any());
        assertThat(respOpt).isPresent();
        assertThat(respOpt.get().getActionDraft()).isNull();
    }

    @Test
    @DisplayName("Tự phục hồi trong 1 lượt: step=0 bị PLAN_GUARD chặn -> step=1 gọi đủ [query_schedule, query_leave] -> step=2 gọi propose_api_action TẠO THẺ NGAY")
    void agentRecoversFromPlanGuardWithinSameTurnAndCreatesDraft() {
        User user = buildUser(19L);
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-self-recover");

        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user)).thenReturn(standardLeaveToolSpecs());

        ToolCall propose = new ToolCall("tc-p1", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "việc gia đình")
        ));
        ToolCall readSched = new ToolCall("tc-s", "query_schedule", Map.of("self", true, "startDate", "2027-01-15"));
        ToolCall readLeave = new ToolCall("tc-l", "query_leave", Map.of("self", true, "year", 2027, "startDate", "2027-01-15"));
        ToolCall proposeRetry = new ToolCall("tc-p2", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "việc gia đình")
        ));

        when(registry.execute(eq("query_schedule"), any(), any())).thenReturn("{\"status\":\"OK\"}");
        when(registry.execute(eq("query_leave"), any(), any())).thenReturn("{\"status\":\"OK\",\"year\":2027,\"annualLeaveAvailableDays\":12.0}");
        when(registry.execute(eq(ProposeApiActionTool.TOOL_NAME), any(ToolExecutionContext.class), any()))
                .thenAnswer(inv -> {
                    ToolExecutionContext ctx = inv.getArgument(1);
                    ChatResponse.ActionDraft draft = ChatResponse.ActionDraft.builder()
                            .actionType("create_leave_request")
                            .title("Đơn xin nghỉ phép")
                            .payload(Map.of("draftId", "draft-recovered"))
                            .build();
                    ctx.setActionEnvelope(new ActionStateEnvelope(
                            "META_API_ACTION", "Đơn xin nghỉ phép", "READY_TO_SUBMIT",
                            draft, List.of(), List.of(), "Đã chuẩn bị thẻ xác nhận."));
                    return "DRAFT_READY";
                });

        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(propose)))
                .thenReturn(new ModelTurnResult(null, List.of(readSched, readLeave)))
                .thenReturn(new ModelTurnResult(null, List.of(proposeRetry)))
                .thenReturn(new ModelTurnResult("Đã chuẩn bị thẻ xác nhận cho ngày 15/01/2027.", List.of()));

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, memory, null);
        var respOpt = orchestrator.runLoop("tạo đơn nghỉ 15/01/2027 lý do việc gia đình", user, Set.of(), null);

        assertThat(respOpt).isPresent();
        assertThat(respOpt.get().getActionDraft()).isNotNull();
        assertThat(respOpt.get().getActionDraft().getPayload()).containsEntry("draftId", "draft-recovered");
        verify(registry, times(1)).execute(eq(ProposeApiActionTool.TOOL_NAME), any(), any());
    }

    @Test
    @DisplayName("Cô lập đa người dùng: User #19 đã precheck 2027-01-15 KHÔNG làm User #20 vượt qua PLAN_GUARD")
    void precheckStateIsStrictlyIsolatedAcrossUsers() {
        User user19 = buildUser(19L);
        User user20 = buildUser(20L);
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-shared-id");
        memory.recordPrecheckState(19L, Set.of("query_schedule", "query_leave"), "2027-01-15");

        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user20)).thenReturn(standardLeaveToolSpecs());

        ToolCall propose = new ToolCall("tc-u20", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "nghỉ phép")
        ));
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(propose)))
                .thenReturn(new ModelTurnResult("Cần kiểm tra dữ liệu của bạn trước.", List.of()));

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, memory, null);
        orchestrator.runLoop("xác nhận", user20, Set.of(), null);
        verify(registry, never()).execute(eq(ProposeApiActionTool.TOOL_NAME), any(), any());
    }

    @Test
    @DisplayName("Cô lập đa hội thoại của CÙNG 1 user: conv-A đã precheck 2027-01-15 nhưng mở conv-B mới phải bị PLAN_GUARD chặn")
    void precheckStateIsStrictlyIsolatedAcrossConversationsOfSameUser() {
        User user19 = buildUser(19L);
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-A");
        memory.recordPrecheckState(19L, Set.of("query_schedule", "query_leave"), "2027-01-15");

        // Chuyển sang hội thoại mới conv-B
        memory.useConversation("conv-B");

        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user19)).thenReturn(standardLeaveToolSpecs());
        ToolCall propose = new ToolCall("tc-convB", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "nghỉ phép")
        ));
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(propose)))
                .thenReturn(new ModelTurnResult("Cần kiểm tra lịch trước.", List.of()));

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, memory, null);
        orchestrator.runLoop("xác nhận", user19, Set.of(), null);
        verify(registry, never()).execute(eq(ProposeApiActionTool.TOOL_NAME), any(), any());
    }

    @Test
    @DisplayName("ChatbotActionJob lỗi cũ hơn 15 phút KHÔNG được bơm vào prompt lượt chat hôm nay (tránh ô nhiễm ngữ cảnh cũ)")
    void staleFailedActionJobOlderThan15MinutesIsNotInjectedIntoPrompt() {
        User user = buildUser(19L);
        ChatbotActionJobRepository jobRepo = mock(ChatbotActionJobRepository.class);
        ChatbotActionJob oldFailedJob = ChatbotActionJob.builder()
                .userId(19L).actionType("create_leave_request").status("FAILED")
                .errorMessage("Lỗi cũ từ 20 phút trước")
                .createdAt(Timestamp.from(Instant.now().minusSeconds(1200)))
                .build();
        when(jobRepo.findFirstByUserIdOrderByCreatedAtDesc(19L)).thenReturn(Optional.of(oldFailedJob));

        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user)).thenReturn(standardLeaveToolSpecs());
        ArgumentCaptor<String> sysPromptCaptor = ArgumentCaptor.forClass(String.class);
        when(llm.generateWithTools(sysPromptCaptor.capture(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult("Chào bạn.", List.of()));

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, new ConversationEntityMemory(), jobRepo);
        orchestrator.runLoop("xin chào", user, Set.of(), null);
        assertThat(sysPromptCaptor.getValue()).doesNotContain("Lỗi cũ từ 20 phút trước");
    }

    @Test
    @DisplayName("GenericApiActionExecutor: HTTP 500 với body HTML không phải JSON vẫn giữ draft, lưu FAILED job và trả fallback rõ ràng")
    void nonJsonHttp500BodyStillPreservesDraftAndPersistsFailedJob() {
        User user = buildUser(19L);
        PendingApiDraftStore draftStore = new PendingApiDraftStore();
        ChatbotActionJobRepository jobRepo = mock(ChatbotActionJobRepository.class);
        RestTemplate restTemplate = mock(RestTemplate.class);
        GenericApiActionExecutor executor = new GenericApiActionExecutor(draftStore, jobRepo, new ObjectMapper());
        ReflectionTestUtils.setField(executor, "restTemplate", restTemplate);

        var draft = draftStore.save(19L, "create_leave_request", "Đơn xin nghỉ phép",
                "POST", "/api/v1/leaves/submit-leave", false, Map.of("startDate", "2027-01-15"));

        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", HttpHeaders.EMPTY,
                        "<html>500 Error</html>".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));

        assertThatThrownBy(() -> executor.executeDraft(draft.draftId(), user, "Bearer ok"))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("500");

        assertThat(draftStore.findForUser(draft.draftId(), 19L)).isPresent();
        ArgumentCaptor<ChatbotActionJob> cap = ArgumentCaptor.forClass(ChatbotActionJob.class);
        verify(jobRepo).save(cap.capture());
        assertThat(cap.getValue().getStatus()).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("Draft hết hạn (>15 phút) bị từ chối sạch sẽ với RESOURCE_NOT_FOUND")
    @SuppressWarnings("unchecked")
    void expiredDraftIsRejectedCleanly() {
        User user = buildUser(19L);
        PendingApiDraftStore draftStore = new PendingApiDraftStore();
        var expired = new PendingApiDraftStore.PendingApiDraft(
                "expired-id", 19L, "create_leave_request", "Đơn nghỉ",
                "POST", "/api/v1/leaves/submit-leave", false, Map.of(),
                Instant.now().minusSeconds(1000));
        ConcurrentHashMap<String, PendingApiDraftStore.PendingApiDraft> internalMap =
                (ConcurrentHashMap<String, PendingApiDraftStore.PendingApiDraft>) ReflectionTestUtils.getField(draftStore, "store");
        internalMap.put("expired-id", expired);

        GenericApiActionExecutor executor = new GenericApiActionExecutor(draftStore, mock(ChatbotActionJobRepository.class), new ObjectMapper());
        assertThatThrownBy(() -> executor.executeDraft("expired-id", user, "Bearer ok"))
                .isInstanceOf(AppException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    @DisplayName("Hai draft liên tiếp (24/12 lỗi 400, 15/01 thành công 200): xóa đúng draft 15/01, không đụng draft 24/12")
    void twoSequentialDraftsIsolateFailureAndSuccessCleanly() {
        User user = buildUser(19L);
        PendingApiDraftStore draftStore = new PendingApiDraftStore();
        ChatbotActionJobRepository jobRepo = mock(ChatbotActionJobRepository.class);
        RestTemplate restTemplate = mock(RestTemplate.class);
        GenericApiActionExecutor executor = new GenericApiActionExecutor(draftStore, jobRepo, new ObjectMapper());
        ReflectionTestUtils.setField(executor, "restTemplate", restTemplate);

        var draftDec = draftStore.save(19L, "create_leave_request", "Nghỉ 24/12",
                "POST", "/api/v1/leaves/submit-leave", false, Map.of("startDate", "2026-12-24"));
        var draftJan = draftStore.save(19L, "create_leave_request", "Nghỉ 15/01",
                "POST", "/api/v1/leaves/submit-leave", false, Map.of("startDate", "2027-01-15"));

        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.BAD_REQUEST, "Bad Request", HttpHeaders.EMPTY,
                        "{\"message\":\"Kỳ công 12/2026 đã xác nhận\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8))
                .thenReturn(ResponseEntity.ok("{\"message\":\"Thành công\"}"));
        when(jobRepo.save(any(ChatbotActionJob.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> executor.executeDraft(draftDec.draftId(), user, "Bearer ok"))
                .isInstanceOf(AppException.class);
        ChatbotActionJob janJob = executor.executeDraft(draftJan.draftId(), user, "Bearer ok");

        assertThat(janJob.getStatus()).isEqualTo("COMPLETED");
        assertThat(draftStore.findForUser(draftDec.draftId(), 19L)).isPresent();
        assertThat(draftStore.findForUser(draftJan.draftId(), 19L)).isEmpty();
    }

    @Test
    @DisplayName("LeaveQueryTool Zero-Oracle RBAC: nhân viên thường tra phép người khác bị PERMISSION_DENIED và KHÔNG gọi AnnualLeaveService")
    void leaveQueryToolEnforcesRbacZeroOracleForOtherUser() {
        ChatbotQuerySupport support = mock(ChatbotQuerySupport.class);
        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        LeaveQueryTool tool = new LeaveQueryTool(support);
        ReflectionTestUtils.setField(tool, "annualLeaveService", annualLeaveService);

        User requester = buildUser(19L);
        when(support.resolveTarget(any(), eq(requester), eq("leave:read")))
                .thenReturn(new ChatbotQuerySupport.TargetResolution(
                        "PERMISSION_DENIED", "Bạn không có quyền xem dữ liệu của nhân sự được yêu cầu.", null, null, null, null, null));
        when(support.toJson(any())).thenAnswer(inv -> new ObjectMapper().writeValueAsString(inv.getArgument(0)));

        ToolExecutionContext ctx = new ToolExecutionContext(requester, LocalDate.of(2026, 12, 24), Set.of(), null);
        String out = tool.execute(ctx, Map.of("self", false, "userId", 99L, "year", 2027));

        assertThat(out).contains("PERMISSION_DENIED");
        assertThat(ctx.isHardPermissionDeniedOnly()).isTrue();
        verify(annualLeaveService, never()).balance(anyLong(), anyInt());
    }

    @Test
    @DisplayName("LeaveQueryTool năm tương lai chưa có kỳ phép (balance ném exception): trả status OK với year=2027, KHÔNG bịa số dư năm 2026")
    void leaveQueryToolHandlesUninitializedFutureYearGracefullyWithoutFallingBackTo2026() {
        ChatbotQuerySupport support = mock(ChatbotQuerySupport.class);
        AnnualLeaveService annualLeaveService = mock(AnnualLeaveService.class);
        LeaveQueryTool tool = new LeaveQueryTool(support);
        ReflectionTestUtils.setField(tool, "annualLeaveService", annualLeaveService);

        User user = buildUser(19L);
        when(support.parsePositiveInt(2027)).thenReturn(2027);
        when(support.resolveTarget(any(), eq(user), eq("leave:read")))
                .thenReturn(new ChatbotQuerySupport.TargetResolution("OK", null, user, null, null, null, null));
        when(support.buildUserBrief(user)).thenReturn(Map.of("id", 19L));
        when(support.toJson(any())).thenAnswer(inv -> new ObjectMapper().writeValueAsString(inv.getArgument(0)));
        when(annualLeaveService.balance(19L, 2027)).thenThrow(new IllegalStateException("Chưa khởi tạo kỳ phép 2027"));

        ToolExecutionContext ctx = new ToolExecutionContext(user, LocalDate.of(2026, 12, 24), Set.of(), null);
        String out = tool.execute(ctx, Map.of("self", true, "year", 2027));

        assertThat(out).contains("\"status\":\"OK\"");
        assertThat(out).contains("\"year\":2027");
        assertThat(out).doesNotContain("annualLeaveAvailableDays");
        verify(annualLeaveService, never()).balance(19L, 2026);
    }

    @Test
    @DisplayName("Output Guardrail: khi propose_api_action trả ACTION_BLOCKED mà LLM vẫn bịa 'Mình đã tạo đơn...' -> ghi đè bằng lý do chặn thật")
    void outputGuardrail_overridesHallucinatedClaimWhenActionBlocked() {
        User user = buildUser(19L);
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        ConversationEntityMemory memory = new ConversationEntityMemory();
        memory.useConversation("conv-action-blocked");

        when(llm.isAvailable()).thenReturn(true);
        when(registry.getSpecsForUser(user)).thenReturn(standardLeaveToolSpecs());
        memory.recordPrecheckState(19L, Set.of("query_schedule", "query_leave"), "2027-01-15");

        ToolCall proposeCall = new ToolCall("c3", ProposeApiActionTool.TOOL_NAME, Map.of(
                "operationId", "create_leave_request",
                "payload", Map.of("startDate", "2027-01-15", "endDate", "2027-01-15", "reason", "khám bệnh")
        ));
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(proposeCall)))
                .thenReturn(new ModelTurnResult(
                        "Mình đã tạo đơn nghỉ không hưởng lương cho bạn với lý do khám bệnh vào ngày 15/01/2027.",
                        List.of()));
        when(registry.execute(eq(ProposeApiActionTool.TOOL_NAME), any(ToolExecutionContext.class), any()))
                .thenReturn("ACTION_BLOCKED: Quỹ phép năm 2027 chưa được hệ thống khởi tạo.");

        UnifiedAgentOrchestrator orchestrator = buildOrchestrator(registry, llm, memory, null);
        var respOpt = orchestrator.runLoop("làm đi", user, Set.of(), null);

        assertThat(respOpt).isPresent();
        ChatResponse resp = respOpt.get();
        assertThat(resp.getActionDraft()).isNull();
        assertThat(resp.getReply()).contains("Chưa thể tạo đơn vì:");
        assertThat(resp.getReply()).contains("Quỹ phép năm 2027 chưa được hệ thống khởi tạo");
        assertThat(resp.getReply()).doesNotContain("Mình đã tạo đơn");
    }
}
