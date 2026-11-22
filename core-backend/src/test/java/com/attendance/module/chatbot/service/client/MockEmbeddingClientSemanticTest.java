package com.attendance.module.chatbot.service.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MockEmbeddingClientSemanticTest {

    private final MockEmbeddingClient client = new MockEmbeddingClient();

    private double sim(String a, String b) {
        return cosineSimilarity(client.embedQuery(a), client.embedQuery(b));
    }

    private static double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) return 0.0;
        double dot = 0.0, normA = 0.0, normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return (normA == 0.0 || normB == 0.0) ? 0.0 : dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    @Test
    @DisplayName("Đồng nghĩa nghiệp vụ khác mặt chữ phải gần nhau hơn câu không liên quan")
    void synonymsShouldBeCloserThanUnrelated() {
        double related = sim("bộ phận tính lương", "Phòng Kế toán - Tài chính Quản trị dòng tiền và bảng lương");
        double unrelated = sim("bộ phận tính lương", "Phòng Kỹ thuật triển khai hệ thống");
        assertTrue(related > unrelated, "related=" + related + " unrelated=" + unrelated);
    }

    @Test
    @DisplayName("Có dấu và không dấu cùng kích hoạt khái niệm nên vẫn gần nhau")
    void accentVariantsShareConcepts() {
        assertTrue(sim("quên chấm công", "quen cham cong") > 0.3);
    }
}
