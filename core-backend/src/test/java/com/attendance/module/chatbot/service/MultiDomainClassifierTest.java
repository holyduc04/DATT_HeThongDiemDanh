package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MultiDomainClassifierTest {

    private MultiDomainClassifier classifier;

    @Mock
    private GeminiChatClient chatClient;

    private MockEmbeddingClient embeddingClient;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        embeddingClient = new MockEmbeddingClient();
        objectMapper = new ObjectMapper();
        classifier = new MultiDomainClassifier(embeddingClient, chatClient);
        classifier.initAnchors();
    }

    @Test
    @DisplayName("Single-domain Vector Embedding: Phân loại chính xác domain SCHEDULE")
    void testClassifySingleDomainSchedule() {
        String query = "ca làm việc hôm nay của tôi kết thúc lúc 12h đúng không";
        MultiDomainClassifier.DomainClassificationResult result = classifier.classify(query);

        assertNotNull(result);
        assertTrue(result.activeDomains().contains(BusinessDomain.SCHEDULE), "Phải nhận diện domain SCHEDULE");
        assertEquals("VECTOR_COSINE", result.classifiedBy());
        assertEquals(Optional.of(LocalTime.of(12, 0)), result.claimedTime());
    }

    @Test
    @DisplayName("Single-domain Vector Embedding: Phân loại chính xác domain LEAVE")
    void testClassifySingleDomainLeave() {
        String query = "tôi còn bao nhiêu ngày phép năm khả dụng";
        MultiDomainClassifier.DomainClassificationResult result = classifier.classify(query);

        assertNotNull(result);
        assertTrue(result.activeDomains().contains(BusinessDomain.LEAVE), "Phải nhận diện domain LEAVE");
        assertEquals("VECTOR_COSINE", result.classifiedBy());
    }

    @Test
    @DisplayName("Single-domain Vector Embedding: Phân loại chính xác domain ATTENDANCE")
    void testClassifySingleDomainAttendance() {
        String query = "hôm nay tôi đã điểm danh chấm công chưa";
        MultiDomainClassifier.DomainClassificationResult result = classifier.classify(query);

        assertNotNull(result);
        assertTrue(result.activeDomains().contains(BusinessDomain.ATTENDANCE), "Phải nhận diện domain ATTENDANCE");
        assertEquals("VECTOR_COSINE", result.classifiedBy());
    }

    @Test
    @DisplayName("Multi-Label Vector Embedding (Quan hệ AND): Nhận diện đồng thời SCHEDULE VÀ LEAVE trong câu hỏi ghép")
    void testClassifyMultiDomainScheduleAndLeave() {
        // Câu hỏi ghép nối quan hệ AND
        String query = "Hôm nay tôi làm ca gì VÀ tôi còn bao nhiêu ngày phép";
        MultiDomainClassifier.DomainClassificationResult result = classifier.classify(query);

        assertNotNull(result);
        Set<BusinessDomain> domains = result.activeDomains();
        assertTrue(domains.contains(BusinessDomain.SCHEDULE), "Phải chứa domain SCHEDULE");
        assertTrue(domains.contains(BusinessDomain.LEAVE), "Phải chứa domain LEAVE");
        assertEquals("VECTOR_COSINE", result.classifiedBy());
    }

    @Test
    @DisplayName("AI NLU Fallback: Gọi Gemini LLM khi câu hỏi trừu tượng hoặc độ tự tin Vector thấp")
    void testClassifyAiFallbackWhenConfidenceLow() {
        when(chatClient.isAvailable()).thenReturn(true);
        String mockAiResponse = "{\"domains\": [\"SCHEDULE\", \"ATTENDANCE\"], \"confidence\": 0.92, \"claimed_time\": \"08:00\"}";
        when(chatClient.generateResponse(anyString(), anyString())).thenReturn(mockAiResponse);

        // Câu hỏi ẩn dụ / trừu tượng
        String abstractQuery = "Liệu sáng nay việc ghé mặt vào máy có tính là kịp giờ không?";
        MultiDomainClassifier.DomainClassificationResult result = classifier.classify(abstractQuery);

        assertNotNull(result);
        assertTrue(result.activeDomains().contains(BusinessDomain.SCHEDULE) || result.activeDomains().contains(BusinessDomain.ATTENDANCE));
    }

    @Test
    @DisplayName("Input rỗng hoặc khoảng trắng: Fallback an toàn về GENERAL")
    void testClassifyBlankMessage() {
        MultiDomainClassifier.DomainClassificationResult result = classifier.classify("   ");

        assertNotNull(result);
        assertTrue(result.activeDomains().contains(BusinessDomain.GENERAL));
        assertEquals("FALLBACK", result.classifiedBy());
    }

    @Test
    @DisplayName("Trích xuất Claimed Time chính xác từ chuỗi câu hỏi")
    void testExtractClaimedTime() {
        assertEquals(Optional.of(LocalTime.of(7, 49)), classifier.extractClaimedTime("bây giờ là 7h49 điểm danh được không"));
        assertEquals(Optional.of(LocalTime.of(17, 30)), classifier.extractClaimedTime("tan làm lúc 17:30"));
        assertEquals(Optional.empty(), classifier.extractClaimedTime("hôm nay tôi làm ca gì"));
    }
}
