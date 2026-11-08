package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChatbotExemplarServiceTest {

    @Mock
    private ChatbotExemplarRepository exemplarRepository;

    @Mock
    private EmbeddingClientFactory embeddingClientFactory;

    @Mock
    private EmbeddingClient embeddingClient;

    private ChatbotExemplarService exemplarService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        when(embeddingClientFactory.getClient()).thenReturn(embeddingClient);
        when(embeddingClient.isAvailable()).thenReturn(true);
        when(embeddingClient.getProviderName()).thenReturn("MOCK");
        when(embeddingClient.getDimension()).thenReturn(4);

        exemplarService = new ChatbotExemplarService(exemplarRepository, embeddingClientFactory, objectMapper);
    }

    @Test
    @DisplayName("Tự động làm giàu solution mới vào CSDL khi câu hỏi chưa từng xuất hiện")
    void recordOrEnrichSolution_NewQuery_SavesExemplar() {
        when(exemplarRepository.findFirstByNaturalQueryAndIsActiveTrue("ca trực tuần này"))
                .thenReturn(Optional.empty());
        when(embeddingClient.embedQuery("ca trực tuần này"))
                .thenReturn(new float[]{0.1f, 0.2f, 0.3f, 0.4f});

        String planJson = "{\"seedType\":\"SELF\",\"projections\":[{\"attribute\":\"ASSIGNED_SHIFT\"}]}";
        exemplarService.recordOrEnrichSolution("ca trực tuần này", planJson, "SCHEDULE", "QUERY_SHIFT");

        ArgumentCaptor<ChatbotExemplar> captor = ArgumentCaptor.forClass(ChatbotExemplar.class);
        verify(exemplarRepository).save(captor.capture());

        ChatbotExemplar saved = captor.getValue();
        assertEquals("ca trực tuần này", saved.getNaturalQuery());
        assertEquals("SCHEDULE", saved.getDomain());
        assertEquals(planJson, saved.getQueryPlanJson());
        assertEquals(1, saved.getUsageCount());
        assertTrue(saved.getIsVerified());
    }

    @Test
    @DisplayName("Cộng dồn điểm tin cậy (Usage Count & Feedback) khi câu hỏi đã có sẵn trong kho")
    void recordOrEnrichSolution_ExistingQuery_IncrementsUsageCount() {
        ChatbotExemplar existing = ChatbotExemplar.builder()
                .id(1L)
                .naturalQuery("lịch làm việc")
                .usageCount(3)
                .positiveFeedback(3)
                .queryPlanJson("{\"old\":\"plan\"}")
                .build();

        when(exemplarRepository.findFirstByNaturalQueryAndIsActiveTrue("lịch làm việc"))
                .thenReturn(Optional.of(existing));

        String newPlan = "{\"new\":\"plan\"}";
        exemplarService.recordOrEnrichSolution("lịch làm việc", newPlan, "SCHEDULE", "QUERY_SHIFT");

        verify(exemplarRepository).save(existing);
        assertEquals(4, existing.getUsageCount());
        assertEquals(4, existing.getPositiveFeedback());
        assertEquals(newPlan, existing.getQueryPlanJson());
    }

    @Test
    @DisplayName("Tìm kiếm Top-K Exemplar tương đồng ngữ nghĩa bằng Cosine Similarity")
    void findSimilarExemplars_ReturnsRankedMatches() {
        when(embeddingClient.embedQuery("lịch làm việc tuần sau"))
                .thenReturn(new float[]{1.0f, 0.0f, 0.0f, 0.0f});

        ChatbotExemplar ex1 = ChatbotExemplar.builder()
                .id(1L)
                .naturalQuery("cho tôi xin lịch làm việc từ 01 đến 08")
                .embeddingVector(new float[]{0.9f, 0.1f, 0.0f, 0.0f}) // high similarity
                .queryPlanJson("{\"plan\":1}")
                .build();

        ChatbotExemplar ex2 = ChatbotExemplar.builder()
                .id(2L)
                .naturalQuery("thông tin trụ sở chính")
                .embeddingVector(new float[]{0.0f, 1.0f, 0.0f, 0.0f}) // low similarity
                .queryPlanJson("{\"plan\":2}")
                .build();

        when(exemplarRepository.findByIsActiveTrue()).thenReturn(List.of(ex1, ex2));

        var results = exemplarService.findSimilarExemplars("lịch làm việc tuần sau", 2, 0.5);

        assertEquals(1, results.size());
        assertEquals("cho tôi xin lịch làm việc từ 01 đến 08", results.get(0).exemplar().getNaturalQuery());
        assertTrue(results.get(0).score() > 0.85);
    }

    @Test
    @DisplayName("Định dạng danh sách Exemplar tương đồng thành khối Dynamic Prompt cho LLM")
    void formatExemplarsForPrompt_GeneratesValidMarkdown() {
        ChatbotExemplar ex = ChatbotExemplar.builder()
                .id(1L)
                .naturalQuery("phòng ban ??")
                .queryPlanJson("{\"seedType\":\"CONTEXT_BRANCH\"}")
                .build();

        var scored = List.of(new ChatbotExemplarService.ScoredExemplar(ex, 0.92));
        String formatted = exemplarService.formatExemplarsForPrompt(scored);

        assertNotNull(formatted);
        assertTrue(formatted.contains("DYNAMIC EXEMPLARS"));
        assertTrue(formatted.contains("phòng ban ??"));
        assertTrue(formatted.contains("0.92"));
        assertTrue(formatted.contains("CONTEXT_BRANCH"));
    }
}
