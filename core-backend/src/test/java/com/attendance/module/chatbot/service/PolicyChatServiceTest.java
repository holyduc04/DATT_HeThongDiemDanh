package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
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
    private GeminiChatClient chatClient;

    @Mock
    private PolicyRepository policyRepository;

    @Mock
    private AuthenticatedUserService authenticatedUserService;

    @Mock
    private UserPersonalContextService userPersonalContextService;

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
                .departmentEntity(department)
                .build();

        policy1 = Policy.builder()
                .id(1L)
                .title("Quy chế Kiểm soát Thời gian Làm việc")
                .visibility(PolicyVisibility.PUBLIC)
                .attachmentUrl("http://localhost:9000/attendance/QuyChe2026.pdf")
                .attachmentName("QuyChe2026.pdf")
                .isActive(true)
                .build();

        when(authenticatedUserService.getCurrentUser()).thenReturn(currentUser);
        when(policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc()).thenReturn(List.of(policy1));
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(policy1));
        when(userPersonalContextService.formatContextForPrompt(any())).thenReturn("");
        when(userPersonalContextService.detectTargetAttribute(anyString())).thenAnswer(inv -> {
            String msg = (String) inv.getArgument(0);
            if (msg == null) return null;
            String lower = msg.toLowerCase();
            if (lower.contains("phép")) return AttributeKey.LEAVE_BALANCE;
            if (lower.contains("muộn")) return AttributeKey.MONTHLY_LATE_COUNT;
            if (lower.contains("trưởng phòng") || lower.contains("quản lý")) return AttributeKey.LINE_MANAGER;
            if (lower.contains("chấm công") || lower.contains("check-in") || lower.contains("check in")) return AttributeKey.TODAY_CHECKIN_STATUS;
            return AttributeKey.USER_FULL_NAME;
        });

        chatService = new PolicyChatService(
                embeddingService,
                chatClient,
                policyRepository,
                authenticatedUserService,
                userPersonalContextService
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
    @DisplayName("KÍCH HOẠT FALLBACK: Khi câu hỏi ngoài phạm vi, hỏi rõ nhu cầu thay vì tự chèn đầu mối liên hệ")
    void shouldTriggerPersonalizedFallbackWhenOutOfScope() {
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());
        when(userPersonalContextService.isPersonalInquiry(anyString())).thenReturn(false);

        ChatRequest request = ChatRequest.builder().message("Thời tiết ngày mai thế nào?").build();
        ChatResponse response = chatService.chat(request);

        assertTrue(response.isFallback(), "Phải đánh dấu cờ fallback = true");
        assertTrue(response.getSources().isEmpty(), "Không được có source trích dẫn sai");
        assertNotNull(response.getContactAdvice());

        assertTrue(response.getReply().contains("bạn đang cần hỗ trợ vấn đề nào?"));
        assertFalse(response.getReply().contains("Nguyễn Văn Trưởng"));
        assertFalse(response.getReply().contains("truong.nv@congty.com"));
        assertFalse(response.getReply().contains("hr@congty.com"), "Không được tự đặt email phòng ban");
    }

    @Test
    @DisplayName("TRẢ LỜI ĐÚNG QUY CHẾ: Trích dẫn Điều khoản và file đính kèm khi tìm thấy dữ liệu liên quan")
    void shouldReturnGroundedAnswerWithSourcesAndAttachment() {
        PolicyEmbeddingService.ScoredChunk scoredChunk = PolicyEmbeddingService.ScoredChunk.builder()
                .chunkId(101L)
                .policyId(1L)
                .sectionCode("DIEU_4")
                .title("Điều 4. Xử lý vi phạm đi muộn")
                .content("Đi muộn bị phạt 50.000 VNĐ / lần vi phạm")
                .score(0.85)
                .build();

        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(scoredChunk));
        when(userPersonalContextService.isPersonalInquiry(anyString())).thenReturn(false);

        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(anyString(), anyString()))
                .thenReturn("Theo Điều 4 của Quy chế, nhân viên đi muộn sẽ bị phạt 50.000 VNĐ vào kỳ lương.");

        ChatRequest request = ChatRequest.builder().message("Đi muộn bị phạt bao nhiêu tiền?").build();
        ChatResponse response = chatService.chat(request);

        assertFalse(response.isFallback(), "Không được kích hoạt cờ fallback");
        assertEquals("Theo Điều 4 của Quy chế, nhân viên đi muộn sẽ bị phạt 50.000 VNĐ vào kỳ lương.", response.getReply());
        assertEquals(1, response.getSources().size());

        ChatResponse.SourceItem source = response.getSources().get(0);
        assertEquals(1L, source.getPolicyId());
        assertEquals("DIEU_4", source.getSectionCode());
        assertEquals("QuyChe2026.pdf", source.getAttachmentName());
        assertEquals("http://localhost:9000/attendance/QuyChe2026.pdf", source.getAttachmentUrl());
    }

    @Test
    @DisplayName("TỰ ĐỘNG DỰ PHÒNG: Khi LLM gặp sự cố hoặc trả về null, trích xuất trực tiếp nội dung điều khoản để trả lời")
    void shouldFallbackToExtractedChunkWhenLlmReturnsNull() {
        PolicyEmbeddingService.ScoredChunk scoredChunk = PolicyEmbeddingService.ScoredChunk.builder()
                .chunkId(102L)
                .policyId(1L)
                .sectionCode("DIEU_5")
                .title("Điều 5. Chế độ làm thêm giờ (Overtime - OT)")
                .content("Mức lương làm thêm giờ: 150% ngày thường, 200% ngày nghỉ")
                .score(0.88)
                .build();

        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(scoredChunk));
        when(userPersonalContextService.isPersonalInquiry(anyString())).thenReturn(false);

        when(chatClient.isAvailable()).thenReturn(true);
        // LLM trả về null do timeout hoặc 503
        when(chatClient.generateResponse(anyString(), anyString())).thenReturn(null);

        ChatRequest request = ChatRequest.builder().message("Lương làm thêm giờ tính thế nào?").build();
        ChatResponse response = chatService.chat(request);

        assertFalse(response.isFallback(), "Không đánh dấu fallback vì đã tìm thấy đúng quy chế");
        assertNotNull(response.getReply());
        assertTrue(response.getReply().contains("Điều 5. Chế độ làm thêm giờ (Overtime - OT)"));
        assertTrue(response.getReply().contains("150% ngày thường"));
        assertEquals(1, response.getSources().size());
        assertEquals("DIEU_5", response.getSources().get(0).getSectionCode());
    }

    @Test
    @DisplayName("CÂU HỎI CÁ NHÂN: Nhân viên hỏi chấm công hôm nay -> Trả lời đúng giờ check-in và trạng thái")
    void shouldAnswerTodayCheckInWhenEmployeeAsksPersonalAttendance() {
        String userMsg = "Hôm nay tôi đã chấm công chưa?";
        when(userPersonalContextService.isPersonalInquiry(userMsg)).thenReturn(true);
        when(embeddingService.searchRelevantChunks(eq(userMsg), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        UserPersonalContextService.UserPersonalSummary summary = new UserPersonalContextService.UserPersonalSummary(
                5L, "Trần Nhân Viên", "nhanvien@congty.com",
                "Phòng Kỹ Thuật", "Nguyễn Văn Trưởng", "truong.nv@congty.com",
                "Đúng giờ", "08:15:30", "Chưa check-out",
                12, 0, 10, 1
        );
        when(userPersonalContextService.getPersonalSummary(currentUser)).thenReturn(summary);
        when(chatClient.isAvailable()).thenReturn(false);

        ChatRequest request = ChatRequest.builder().message(userMsg).build();
        ChatResponse response = chatService.chat(request);

        assertFalse(response.isFallback(), "Không được đánh dấu fallback");
        assertTrue(response.getSources().isEmpty(), "Không trích dẫn nhầm policy");
        assertNotNull(response.getReply());
        assertTrue(response.getReply().contains("Trần Nhân Viên"));
        assertTrue(response.getReply().contains("08:15:30"));
        assertTrue(response.getReply().contains("Đúng giờ"));
        assertTrue(response.getReply().contains("chưa check-out"));
    }

    @Test
    @DisplayName("CÂU HỎI CÁ NHÂN: Nhân viên hỏi ngày phép -> Trả lời đúng số ngày phép khả dụng")
    void shouldAnswerRemainingLeaveDaysWhenEmployeeAsksLeaveBalance() {
        String userMsg = "Tôi còn bao nhiêu ngày phép?";
        when(userPersonalContextService.isPersonalInquiry(userMsg)).thenReturn(true);
        when(embeddingService.searchRelevantChunks(eq(userMsg), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        UserPersonalContextService.UserPersonalSummary summary = new UserPersonalContextService.UserPersonalSummary(
                5L, "Trần Nhân Viên", "nhanvien@congty.com",
                "Phòng Kỹ Thuật", "Nguyễn Văn Trưởng", "truong.nv@congty.com",
                "Đúng giờ", "08:15:30", "17:30:00",
                14, 1, 11, 2
        );
        when(userPersonalContextService.getPersonalSummary(currentUser)).thenReturn(summary);
        when(chatClient.isAvailable()).thenReturn(false);

        ChatRequest request = ChatRequest.builder().message(userMsg).build();
        ChatResponse response = chatService.chat(request);

        assertFalse(response.isFallback());
        assertNotNull(response.getReply());
        assertTrue(response.getReply().contains("11 ngày"));
        assertTrue(response.getReply().contains("2 ngày"));
    }

    @Test
    @DisplayName("CÂU HỎI CÁ NHÂN: Nhân viên hỏi thống kê đi muộn tháng này -> Trả lời đúng số lần đi muộn")
    void shouldAnswerLateStatisticsWhenEmployeeAsksLateCount() {
        String userMsg = "Tháng này tôi đi muộn mấy lần?";
        when(userPersonalContextService.isPersonalInquiry(userMsg)).thenReturn(true);
        when(embeddingService.searchRelevantChunks(eq(userMsg), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        UserPersonalContextService.UserPersonalSummary summary = new UserPersonalContextService.UserPersonalSummary(
                5L, "Trần Nhân Viên", "nhanvien@congty.com",
                "Phòng Kỹ Thuật", "Nguyễn Văn Trưởng", "truong.nv@congty.com",
                "Đúng giờ", "08:15:30", "17:30:00",
                18, 3, 9, 0
        );
        when(userPersonalContextService.getPersonalSummary(currentUser)).thenReturn(summary);
        when(chatClient.isAvailable()).thenReturn(false);

        ChatRequest request = ChatRequest.builder().message(userMsg).build();
        ChatResponse response = chatService.chat(request);

        assertFalse(response.isFallback());
        assertNotNull(response.getReply());
        assertTrue(response.getReply().contains("18 ngày"));
        assertTrue(response.getReply().contains("3 lần"));
    }

    @Test
    @DisplayName("CÂU HỎI CÁ NHÂN: Nhân viên hỏi Trưởng phòng của mình -> Trả lời đích danh Quản lý trực tiếp")
    void shouldAnswerLineManagerWhenEmployeeAsksManager() {
        String userMsg = "Trưởng phòng của tôi là ai?";
        when(userPersonalContextService.isPersonalInquiry(userMsg)).thenReturn(true);
        when(embeddingService.searchRelevantChunks(eq(userMsg), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        UserPersonalContextService.UserPersonalSummary summary = new UserPersonalContextService.UserPersonalSummary(
                5L, "Trần Nhân Viên", "nhanvien@congty.com",
                "Phòng Kỹ Thuật", "Nguyễn Văn Trưởng", "truong.nv@congty.com",
                "Đúng giờ", "08:15:30", "17:30:00",
                18, 1, 9, 0
        );
        when(userPersonalContextService.getPersonalSummary(currentUser)).thenReturn(summary);
        when(chatClient.isAvailable()).thenReturn(false);

        ChatRequest request = ChatRequest.builder().message(userMsg).build();
        ChatResponse response = chatService.chat(request);

        assertFalse(response.isFallback());
        assertNotNull(response.getReply());
        assertTrue(response.getReply().contains("Nguyễn Văn Trưởng"));
        assertTrue(response.getReply().contains("truong.nv@congty.com"));
    }

    @Test
    @DisplayName("BẢO MẬT & GROUNDING: LLM nhận được khối THÔNG TIN CÁ NHÂN của chính currentUser đang đăng nhập")
    void shouldGroundPersonalDataIntoLlmPromptWhenLlmIsAvailable() {
        String userMsg = "Hôm nay tôi đã chấm công chưa?";
        when(userPersonalContextService.isPersonalInquiry(userMsg)).thenReturn(true);
        when(embeddingService.searchRelevantChunks(eq(userMsg), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        String personalContextText = "=== THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH CỦA NHÂN VIÊN ĐANG HỎI ===\n- Họ và tên: Trần Nhân Viên";
        when(userPersonalContextService.formatContextForPrompt(currentUser)).thenReturn(personalContextText);

        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(anyString(), contains("THÔNG TIN CÁ NHÂN VÀ DỮ LIỆU HIỆN HÀNH")))
                .thenReturn("Chào anh Trần Nhân Viên, hôm nay anh đã check-in lúc 08:15:30 đúng giờ rồi nhé!");

        ChatRequest request = ChatRequest.builder().message(userMsg).build();
        ChatResponse response = chatService.chat(request);

        assertFalse(response.isFallback());
        assertEquals("Chào anh Trần Nhân Viên, hôm nay anh đã check-in lúc 08:15:30 đúng giờ rồi nhé!", response.getReply());

        // Đảm bảo chỉ gọi với currentUser từ token/session, không nhận ID ngoài luồng
        verify(userPersonalContextService).formatContextForPrompt(currentUser);
    }

    @Test
    @DisplayName("ENRICHED RAG: Tự động làm giàu truy vấn Vector khi người dùng hỏi mốc thời gian suy diễn 'sau 8h15'")
    void shouldEnrichVectorSearchQueryWhenUserAsksAboutPenaltyOffset() {
        String userMsg = "số tiền phạt khi checkin sau 8h15 là bao nhiêu";

        when(embeddingService.searchRelevantChunks(contains("15 phút"), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(
                        PolicyEmbeddingService.ScoredChunk.builder()
                                .chunkId(1L)
                                .policyId(1L)
                                .sectionCode("QD_01")
                                .title("Quy định xử phạt đi muộn")
                                .content("Nhân viên đến muộn quá 15 phút sẽ bị phạt 150.000 VNĐ.")
                                .score(0.92)
                                .build()
                ));

        when(policyRepository.findAllById(anySet())).thenReturn(List.of(
                Policy.builder().id(1L).title("Quy chế nội bộ").visibility(PolicyVisibility.PUBLIC).build()
        ));

        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(anyString(), anyString()))
                .thenReturn("Theo quy chế, check-in sau 8h15 sẽ bị phạt 150.000 VNĐ.");

        ChatRequest request = ChatRequest.builder().message(userMsg).build();
        ChatResponse response = chatService.chat(request);

        assertNotNull(response);
        assertNotNull(response.getReply());
        // Xác minh embeddingService đã được gọi với query ĐƯỢC LÀM GIÀU chứa "15 phút"
        verify(embeddingService).searchRelevantChunks(contains("15 phút"), anySet(), anyInt(), anyDouble());
    }

    @Test
    @DisplayName("GENERALIZED ACTION CONSULTATION: Khi người dùng hỏi tư vấn nghỉ ốm không có ngày, chuyển ngữ cảnh vào prompt LLM")
    void shouldProvideConsultativeAdviceForSickLeaveInquiry() {
        ActionIntentParser intentParser = new ActionIntentParser(null, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "actionIntentParser", intentParser);

        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(anyString(), contains("ACTION & WORKFLOW ASSISTANCE")))
                .thenReturn("Chào bạn, bạn giữ gìn sức khỏe nhé! Bạn có thể liên hệ Quản lý Nguyễn Văn Trưởng (truong.nv@congty.com). Bạn dự kiến nghỉ từ ngày nào?");

        ChatRequest request = ChatRequest.builder().message("tôi bị ốm, tôi có thể liên hệ ai để xin nghỉ").build();
        ChatResponse response = chatService.chat(request);

        assertNotNull(response);
        assertFalse(response.isFallback());
        assertTrue(response.getReply().contains("Nguyễn Văn Trưởng"));
        // Xác minh Prompt gửi đến Gemini chứa khối chỉ dẫn tư vấn thấu cảm và danh bạ Quản lý
        verify(chatClient).generateResponse(anyString(), contains("Nguyễn Văn Trưởng"));
    }

    @Test
    @DisplayName("MISSING SLOTS GUIDANCE: Khi người dùng nói 'tôi muốn tạo 1 đơn xin nghỉ phép' mà chưa có ngày/lý do, prompt hướng dẫn LLM hỏi lại thông tin còn thiếu")
    void shouldAskForMissingSlotsWhenRequestingLeaveWithoutDates() {
        ActionIntentParser intentParser = new ActionIntentParser(null, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "actionIntentParser", intentParser);

        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(anyString(), contains("CHƯA CUNG CẤP CÁC THÔNG TIN BẮT BUỘC")))
                .thenReturn("Chào bạn! Bạn dự kiến xin nghỉ từ ngày nào đến ngày nào (và lý do là gì) để mình kiểm tra lịch ca và tạo đơn giúp bạn nhé?");

        ChatRequest request = ChatRequest.builder().message("tôi muốn tạo 1 đơn xin nghỉ phép").build();
        ChatResponse response = chatService.chat(request);

        assertNotNull(response);
        assertFalse(response.isFallback());
        assertTrue(response.getReply().contains("từ ngày nào đến ngày nào"));
        // Xác minh Prompt gửi đến Gemini chứa chỉ dẫn không tự suy đoán ngày
        verify(chatClient).generateResponse(anyString(), contains("TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai"));
    }

    @Test
    @DisplayName("SHIFT REGISTRATION INTENT: Khi người dùng nói 'tôi muốn tạo đơn đăng ký ca làm', hệ thống nhận diện đúng ý định ca và hỏi thông tin ca/ngày còn thiếu thay vì từ chối hay suy đoán")
    void shouldAskForShiftDetailsWhenRegisteringShiftWithoutDetails() {
        ActionIntentParser intentParser = new ActionIntentParser(null, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "actionIntentParser", intentParser);

        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(anyString(), contains("Đơn xin đổi/đăng ký ca làm việc")))
                .thenReturn("Chào bạn! Để hỗ trợ đăng ký ca làm việc, bạn dự kiến làm vào ngày nào và muốn đăng ký ca nào nhé?");

        ChatRequest request = ChatRequest.builder().message("tôi muốn tạo đơn đăng ký ca làm").build();
        ChatResponse response = chatService.chat(request);

        assertNotNull(response);
        assertFalse(response.isFallback());
        verify(chatClient).generateResponse(anyString(), contains("Đơn xin đổi/đăng ký ca làm việc"));
        verify(chatClient).generateResponse(anyString(), contains("TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai"));
    }

    @Test
    @DisplayName("USER CONSENT WITHOUT PENDING DRAFT: Khi người dùng nói 'có' mà chưa có draft ngày trong bộ nhớ, hệ thống hỏi lại ngày")
    void shouldPromptForDatesWhenUserSaysYesWithoutPendingDraft() {
        ActionIntentParser intentParser = new ActionIntentParser(null, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "actionIntentParser", intentParser);
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "conversationEntityMemory", new com.attendance.module.chatbot.engine.context.ConversationEntityMemory());

        ChatRequest request = ChatRequest.builder().message("có").build();
        ChatResponse response = chatService.chat(request);

        assertNotNull(response);
        assertTrue(response.getReply().contains("từ ngày nào đến ngày nào"));
    }

    @Test
    @DisplayName("SELECTIVE CAPABILITY INJECTION: Câu vu vơ ('hôm nay tôi mệt quá') được inject năng lực, strip marker và lưu suggestedActionType")
    void shouldInjectCapabilitiesStripMarkerAndRecordSuggestionOnCasualMessage() {
        var memory = new com.attendance.module.chatbot.engine.context.ConversationEntityMemory();
        var leaveContract = mock(com.attendance.module.chatbot.engine.action.ActionContract.class);
        when(leaveContract.getActionType()).thenReturn(com.attendance.module.chatbot.engine.action.ActionType.CREATE_LEAVE_REQUEST);
        when(leaveContract.getTitle()).thenReturn("Đơn xin nghỉ phép");
        when(leaveContract.getDescription()).thenReturn("Tạo đơn xin nghỉ phép năm hoặc nghỉ ốm.");
        var registry = new com.attendance.module.chatbot.engine.action.ActionRegistry(List.of(leaveContract));
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "conversationEntityMemory", memory);
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "actionRegistry", registry);

        when(chatClient.isAvailable()).thenReturn(true);
        when(chatClient.generateResponse(anyString(), contains("NĂNG LỰC TÁC VỤ TRỢ LÝ HỖ TRỢ TRÊN HỆ THỐNG")))
                .thenReturn("Nghe bạn mệt mà thương quá, bạn cố gắng nghỉ ngơi nhé! Nếu cần xin nghỉ phép hôm nay, mình có thể chuẩn bị sẵn đơn giúp bạn không? [[SUGGEST_ACTION:CREATE_LEAVE_REQUEST]]");

        ChatResponse response = chatService.chat(ChatRequest.builder().message("hôm nay tôi mệt quá").build());

        assertNotNull(response);
        assertFalse(response.isFallback());
        assertFalse(response.getReply().contains("SUGGEST_ACTION"));
        assertTrue(response.getReply().contains("chuẩn bị sẵn đơn"));
        verify(chatClient).generateResponse(anyString(), contains("[CREATE_LEAVE_REQUEST]"));
        verifyNoInteractions(embeddingService);
        assertEquals(
                com.attendance.module.chatbot.engine.action.ActionType.CREATE_LEAVE_REQUEST,
                memory.getOrCreateDialogueSession(currentUser.getId()).getSuggestedActionType()
        );
    }

    @Test
    @DisplayName("SELECTIVE CAPABILITY INJECTION: Khi QueryPlanExecutor đã có dữ liệu trả lời, KHÔNG inject menu năng lực vào prompt")
    void shouldNotInjectCapabilitiesWhenQueryExecutionHasAnswer() {
        var leaveContract = mock(com.attendance.module.chatbot.engine.action.ActionContract.class);
        when(leaveContract.getActionType()).thenReturn(com.attendance.module.chatbot.engine.action.ActionType.CREATE_LEAVE_REQUEST);
        when(leaveContract.getTitle()).thenReturn("Đơn xin nghỉ phép");
        when(leaveContract.getDescription()).thenReturn("Tạo đơn xin nghỉ phép năm hoặc nghỉ ốm.");
        var registry = new com.attendance.module.chatbot.engine.action.ActionRegistry(List.of(leaveContract));
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "actionRegistry", registry);

        var queryExecution = new com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.ExecutionResult(
                null,
                java.util.Set.of(),
                java.util.Set.of(),
                java.util.Set.of(),
                "Bạn còn 5 ngày phép năm khả dụng."
        );

        String prompt = (String) org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                chatService,
                "buildUnifiedPrompt",
                "tôi còn bao nhiêu ngày phép",
                null,
                queryExecution,
                "",
                currentUser,
                null
        );

        assertNotNull(prompt);
        assertFalse(prompt.contains("NĂNG LỰC TÁC VỤ TRỢ LÝ HỖ TRỢ TRÊN HỆ THỐNG"));
    }

    @Test
    @DisplayName("UNSUPPORTED ACTION: Khi yêu cầu tạo đơn chưa hỗ trợ (đăng ký lịch làm), prompt phải bơm danh mục năng lực & chỉ dẫn báo chưa hỗ trợ")
    void shouldInjectUnsupportedActionGuardWhenRequestingUnknownActionType() {
        var leaveContract = mock(com.attendance.module.chatbot.engine.action.ActionContract.class);
        when(leaveContract.getActionType()).thenReturn(com.attendance.module.chatbot.engine.action.ActionType.CREATE_LEAVE_REQUEST);
        when(leaveContract.getTitle()).thenReturn("Đơn xin nghỉ phép");
        when(leaveContract.getDescription()).thenReturn("Tạo đơn xin nghỉ phép năm hoặc nghỉ ốm.");
        var registry = new com.attendance.module.chatbot.engine.action.ActionRegistry(List.of(leaveContract));
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "actionRegistry", registry);

        when(chatClient.isAvailable()).thenReturn(true);
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble())).thenReturn(List.of());
        when(chatClient.generateResponse(anyString(), anyString())).thenReturn("Hiện tại hệ thống chưa hỗ trợ tạo đơn đăng ký lịch làm qua trợ lý.");

        var resp = chatService.chat(ChatRequest.builder().message("tạo cho tôi đơn đăng ký lịch làm tuần tới").build());
        assertNotNull(resp);
        assertFalse(resp.isFallback());

        var sysCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        var promptCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(chatClient).generateResponse(sysCaptor.capture(), promptCaptor.capture());

        assertTrue(sysCaptor.getValue().contains("chưa có trong danh mục, phải báo rõ hệ thống hiện chưa hỗ trợ"));
        assertTrue(promptCaptor.getValue().contains("NĂNG LỰC TÁC VỤ TRỢ LÝ HỖ TRỢ TRÊN HỆ THỐNG"));
        assertTrue(promptCaptor.getValue().contains("tuyệt đối không tự suy đoán hay ép sang loại đơn khác"));
    }

    @Test
    @DisplayName("CROSS-CHECK ENGINE + RAG: Câu hỏi có giả định sai trên ngày nghỉ phải truyền đồng thời Engine + RAG + Rule kiểm chứng")
    void shouldIncludeBothCoreEngineAndRagForFalsePremiseOnOffDay() {
        when(chatClient.isAvailable()).thenReturn(true);
        Policy policy = Policy.builder()
                .id(1L)
                .title("Quy chế mới về thời gian làm việc")
                .effectiveFrom(java.time.LocalDate.of(2026, 11, 5))
                .build();
        when(policyRepository.findAllById(anySet())).thenReturn(List.of(policy));
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(List.of(new PolicyEmbeddingService.ScoredChunk(
                        1L, 1L, "Điều 4", "Xử lý vi phạm", "Đi muộn quá 15 phút phạt 150.000 VNĐ", 0.91)));

        var queryExecution = new com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.ExecutionResult(
                null,
                java.util.Set.of(currentUser.getId()),
                java.util.Set.of(currentUser.getId()),
                java.util.Set.of(),
                "Hôm nay bạn không có ca làm việc được phân công trên hệ thống."
        );
        var mockExecutor = mock(com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.class);
        when(mockExecutor.toFactEnvelope(any(), any())).thenReturn(
                com.attendance.module.chatbot.service.contract.CoreFactEnvelope.resolved(
                        "nay tôi đi muộn, có bị phạt 200k không ?",
                        java.util.Map.of("candidateCount", 1),
                        "Hôm nay bạn không có ca làm việc được phân công trên hệ thống."
                )
        );
        org.springframework.test.util.ReflectionTestUtils.setField(chatService, "queryPlanExecutor", mockExecutor);

        String prompt = (String) org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                chatService,
                "buildUnifiedPrompt",
                "nay tôi đi muộn, có bị phạt 200k không ?",
                null,
                queryExecution,
                "--- [VĂN BẢN QUY CHẾ: \"Quy chế mới về thời gian làm việc\" | NGÀY ÁP DỤNG / HIỆU LỰC: 05/11/2026] ---\nĐi muộn quá 15 phút phạt 150.000 VNĐ\n\n",
                currentUser,
                null
        );

        assertTrue(prompt.contains("Hôm nay bạn không có ca làm việc"));
        assertTrue(prompt.contains("150.000 VNĐ"));

        String sysInstruction = (String) org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                chatService, "getSystemInstruction");
        assertNotNull(sysInstruction);
        assertTrue(sysInstruction.contains("Kiểm chứng & đính chính mọi thông tin sai trong câu hỏi"));
    }
}

