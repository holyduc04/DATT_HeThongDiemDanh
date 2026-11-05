package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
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

        chatService = new PolicyChatService(embeddingService, chatClient, policyRepository, authenticatedUserService);
    }

    @Test
    @DisplayName("KÍCH HOẠT FALLBACK: Khi câu hỏi ngoài phạm vi, chỉ dẫn liên hệ đích danh Trưởng phòng và HR")
    void shouldTriggerPersonalizedFallbackWhenOutOfScope() {
        when(embeddingService.searchRelevantChunks(anyString(), anySet(), anyInt(), anyDouble()))
                .thenReturn(Collections.emptyList());

        ChatRequest request = ChatRequest.builder().message("Thời tiết ngày mai thế nào?").build();
        ChatResponse response = chatService.chat(request);

        assertTrue(response.isFallback(), "Phải đánh dấu cờ fallback = true");
        assertTrue(response.getSources().isEmpty(), "Không được có source trích dẫn sai");
        assertNotNull(response.getContactAdvice());

        // Khẳng định có thông tin đích danh Trưởng phòng
        assertTrue(response.getReply().contains("Nguyễn Văn Trưởng"));
        assertTrue(response.getReply().contains("truong.nv@congty.com"));
        assertTrue(response.getReply().contains("hr@congty.com"));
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
}
