package com.attendance.module.chatbot.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class VectorSimilarityMathTest {

    private final PolicyEmbeddingService service = new PolicyEmbeddingService(null, null, null, null);

    @Test
    @DisplayName("Nên tính chính xác Cosine Similarity cho các vector cơ bản")
    void shouldComputeCosineSimilarityAccurately() {
        // Hai vector trùng hướng
        float[] v1 = new float[]{1.0f, 2.0f, 3.0f};
        float[] v2 = new float[]{2.0f, 4.0f, 6.0f};
        assertEquals(1.0, service.computeCosineSimilarity(v1, v2), 1e-6);

        // Hai vector vuông góc
        float[] v3 = new float[]{1.0f, 0.0f};
        float[] v4 = new float[]{0.0f, 1.0f};
        assertEquals(0.0, service.computeCosineSimilarity(v3, v4), 1e-6);

        // Hai vector ngược hướng
        float[] v5 = new float[]{1.0f, 1.0f};
        float[] v6 = new float[]{-1.0f, -1.0f};
        assertEquals(-1.0, service.computeCosineSimilarity(v5, v6), 1e-6);

        // Vector rỗng hoặc null
        assertEquals(0.0, service.computeCosineSimilarity(null, v1));
        assertEquals(0.0, service.computeCosineSimilarity(new float[0], v1));
    }

    @Test
    @DisplayName("Benchmark hiệu năng: tính 1000 vector 1536 chiều phải hoàn tất dưới 200ms")
    void benchmarkOneThousandVectorsPerformance() {
        Random random = new Random(42);
        int dims = 1536;
        int count = 1000;

        float[] query = new float[dims];
        for (int i = 0; i < dims; i++) {
            query[i] = random.nextFloat();
        }

        float[][] database = new float[count][dims];
        for (int c = 0; c < count; c++) {
            for (int i = 0; i < dims; i++) {
                database[c][i] = random.nextFloat();
            }
        }

        long start = System.nanoTime();
        double totalScore = 0.0;
        for (int c = 0; c < count; c++) {
            totalScore += service.computeCosineSimilarity(query, database[c]);
        }
        long durationMs = (System.nanoTime() - start) / 1_000_000;

        assertTrue(totalScore > 0);
        assertTrue(durationMs < 200, "Tính toán 1000 vector 1536-dims in-memory phải dưới 200ms (thực tế: " + durationMs + "ms)");
    }
}
