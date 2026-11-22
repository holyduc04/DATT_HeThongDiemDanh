package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.contract.ActionLifecyclePort;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PolicyChatServiceTest {

    @Mock
    private PolicyEmbeddingService embeddingService;

    @Mock
    private ChatModelClient chatClient;

    @Mock
    private PolicyRepository policyRepository;

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    @Mock
    private QueryPlanExecutor queryPlanExecutor;

    private PolicyChatService chatService;

    private User currentUser;
    private User manager;
    private Department department;
    private Policy policy1;

    @BeforeEach
    void setUp() {
        manager = User.builder()
                .id(2L)
                .fullName("Nguyễn Văn Trưởng")
                .email("truong.nv@congty.com")
                .build();

        department = Department.builder()
                .id(10L)
                .departmentName("Phòng Kỹ Thuật")
                .manager(manager)
                .build();

        currentUser = User.builder()
                .id(5L)
                .fullName("Trần Nhân Viên")
                .email("nhanvien@congty.com")
                .role("ROLE_EMPLOYEE")
                .departmentEntity(department)
                .build();

        policy1 = Policy.builder()
                .id(1L)
                .title("Quy chế Kiểm soát Thời gian Làm việc")
                .visibility(PolicyVisibility.PUBLIC)
                .effectiveFrom(LocalDate.of(2026, 11, 5))
                .attachmentUrl("http://localhost:9000/attendance/QuyChe2026.pdf")
                .attachmentName("QuyChe2026.pdf")
                .isActive(true)
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(currentUser);
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(policy1));
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(policy1));

        chatService = new PolicyChatService(
                embeddingService,
                chatClient,
                policyRepository,
                authenticatedUserService,
                queryPlanExecutor
        );
    }

    @Test
    @DisplayName("LƯỢT HỘI THOẠI: lời chào không gọi embedding hoặc model")
    void shouldRespondToGreetingWithoutCallingAiServices() {
        ChatResponse response = chatService.chat(ChatRequest.builder().message("chào bạn").build());

        assertTrue(response.getReply().contains("Bạn đang cần hỗ trợ việc gì?"));
        assertFalse(response.isFallback());
        verifyNoInteractions(embeddingService, chatClient);
    }

    @Test
    @DisplayName("KÍCH HOẠT FALLBACK: Khi không tìm thấy dữ liệu hay quy chế phù hợp, trả fallback lịch sự")
    void shouldTriggerSmartFallbackWhenNoDataOrPolicyFound() {
        when(chatClient.isAvailable()).thenReturn(false);
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        ChatResponse response = chatService.chat(ChatRequest.builder().message("thời tiết hôm nay ở sao Hỏa thế nào?").build());

        assertTrue(response.isFallback());
        assertTrue(response.getReply().contains("chưa có đủ thông tin"));
        assertNotNull(response.getContactAdvice());
    }

    @Test
    @DisplayName("OFFLINE CORE: Ghép đủ sự thật CSDL + trích đoạn Quy chế RAG + SourceItem trong cùng 1 CanonicalTurnBundle")
    void shouldComposeCanonicalOfflineBundleWithDatabaseAndPolicyFacts() {
        when(chatClient.isAvailable()).thenReturn(false);
        when(queryPlanExecutor.execute(anyString(), eq(currentUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(
                        null, Set.of(5L), Set.of(5L), Set.of(),
                        "Hôm nay bạn không có ca làm việc (ngày nghỉ theo lịch)."));
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(new PolicyEmbeddingService.ScoredChunk(
                        10L, 1L, "Điều 4", "Xử lý vi phạm đi muộn",
                        "Đi muộn quá 15 phút bị phạt 150.000 VNĐ.", 0.91)));

        ChatResponse response = chatService.chat(ChatRequest.builder()
                .message("nay tôi đi muộn có bị phạt 200k không?").build());

        assertFalse(response.isFallback());
        assertTrue(response.getReply().contains("Hôm nay bạn không có ca làm việc"));
        assertTrue(response.getReply().contains("150.000 VNĐ"));
        assertTrue(response.getReply().contains("05/11/2026"));
        assertEquals(1, response.getSources().size());
        assertEquals("Quy chế Kiểm soát Thời gian Làm việc", response.getSources().get(0).getPolicyTitle());
    }

    @Test
    @DisplayName("ONLINE TOOL CALLING: Khi Model online và UnifiedAgentOrchestrator khả dụng, ưu tiên chạy Tool Calling loop")
    void shouldRouteToUnifiedAgentOrchestratorWhenOnline() {
        UnifiedAgentOrchestrator orchestrator = mock(UnifiedAgentOrchestrator.class);
        when(orchestrator.isModelAvailable()).thenReturn(true);
        ChatResponse expected = ChatResponse.builder()
                .reply("Phản hồi đã được Model căn chỉnh văn phong từ Tool Core.")
                .fallback(false)
                .sources(List.of())
                .build();
        when(orchestrator.runLoop(anyString(), eq(currentUser), anySet(), anyString()))
                .thenReturn(Optional.of(expected));
        ReflectionTestUtils.setField(chatService, "unifiedAgentOrchestrator", orchestrator);

        ChatResponse actual = chatService.chat(ChatRequest.builder().message("hôm nay tôi có ca nào không?").build());

        assertSame(expected, actual);
        verify(orchestrator).runLoop(eq("hôm nay tôi có ca nào không?"), eq(currentUser), anySet(), anyString());
    }

    @Test
    @DisplayName("ONLINE FALLBACK TO OFFLINE: Khi Tool Calling trả empty, tự động chuyển về lõi Offline chuẩn")
    void shouldFallbackToCanonicalOfflineCoreWhenOnlineLoopReturnsEmpty() {
        UnifiedAgentOrchestrator orchestrator = mock(UnifiedAgentOrchestrator.class);
        when(orchestrator.isModelAvailable()).thenReturn(true);
        when(orchestrator.runLoop(anyString(), eq(currentUser), anySet(), anyString()))
                .thenReturn(Optional.empty());
        ReflectionTestUtils.setField(chatService, "unifiedAgentOrchestrator", orchestrator);
        when(chatClient.isAvailable()).thenReturn(false);

        when(queryPlanExecutor.execute(anyString(), eq(currentUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(
                        null, Set.of(5L), Set.of(5L), Set.of(),
                        "Bạn còn 7 ngày phép năm khả dụng."));
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        ChatResponse actual = chatService.chat(ChatRequest.builder().message("tôi còn bao nhiêu ngày phép năm?").build());

        assertFalse(actual.isFallback());
        assertTrue(actual.getReply().contains("7 ngày phép năm"));
    }

    @Test
    @DisplayName("ACTION LIFECYCLE: Khi ActionLifecyclePort xử lý đơn, trả đúng reply & ActionDraft")
    void shouldReturnActionDraftFromActionLifecyclePort() {
        when(chatClient.isAvailable()).thenReturn(false);
        ActionLifecyclePort port = mock(ActionLifecyclePort.class);
        ChatResponse.ActionDraft draft = ChatResponse.ActionDraft.builder()
                .actionType("CREATE_LEAVE_REQUEST")
                .title("Đơn xin nghỉ phép")
                .status("READY_TO_SUBMIT")
                .build();
        when(port.evaluateTurn(anyString(), eq(currentUser), anyString()))
                .thenReturn(Optional.of(new ActionStateEnvelope(
                        "CREATE_LEAVE_REQUEST", "Đơn xin nghỉ phép", "DRAFT_PROPOSED",
                        draft, List.of(), List.of(), "Mình đã chuẩn bị sẵn Đơn xin nghỉ phép cho bạn.")));
        ReflectionTestUtils.setField(chatService, "actionLifecyclePort", port);

        ChatResponse response = chatService.chat(ChatRequest.builder()
                .message("tạo đơn xin nghỉ phép ngày mai").build());

        assertFalse(response.isFallback());
        assertNotNull(response.getActionDraft());
        assertEquals("CREATE_LEAVE_REQUEST", response.getActionDraft().getActionType());
        assertTrue(response.getReply().contains("Đơn xin nghỉ phép"));
    }

    @Test
    @DisplayName("PHÂN QUYỀN QUY CHẾ: Nhân viên thường không được thấy Policy PRIVATE của phòng ban khác")
    void shouldFilterPrivatePoliciesForRegularEmployee() {
        when(chatClient.isAvailable()).thenReturn(false);
        Department otherDept = Department.builder().id(99L).departmentName("Phòng Kế toán").build();
        Policy privatePolicy = Policy.builder()
                .id(2L)
                .title("Quy chế nội bộ Kế toán")
                .visibility(PolicyVisibility.PRIVATE)
                .department(otherDept)
                .isActive(true)
                .build();
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(policy1, privatePolicy));
        when(embeddingService.searchRelevantChunks(anyString(), eq(Set.of(1L)), anyInt(), anyDouble()))
                .thenReturn(List.of(new PolicyEmbeddingService.ScoredChunk(
                        11L, 1L, "Điều 1", "Quy định chung", "Giờ làm việc 8h00 - 17h30", 0.88)));

        ChatResponse response = chatService.chat(ChatRequest.builder()
                .message("quy định giờ làm việc công ty là mấy giờ?").build());

        assertFalse(response.isFallback());
        assertTrue(response.getReply().contains("8h00 - 17h30"));
        verify(embeddingService).searchRelevantChunks(anyString(), eq(Set.of(1L)), anyInt(), anyDouble());
    }
}
