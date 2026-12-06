package com.attendance.module.chatbot.service.client;

import java.util.List;

public interface EmbeddingClient {

    /**
     * Embed a single text chunk for knowledge storage / indexing.
     */
    float[] embedDocument(String text);

    /**
     * Embed a user query for similarity search / retrieval.
     */
    float[] embedQuery(String query);

    /**
     * Embed a batch of text chunks in a single HTTP request.
     */
    List<float[]> embedBatch(List<String> texts);

    int getDimension();

    String getProviderName();

    boolean isAvailable();

    /**
     * Trả {@code true} nếu client chạy nội bộ tốc độ cao (&lt; 50ms, vd Local ONNX Server hoặc Mock),
     * cho phép {@code ChatbotExecutionRouter} quét Tầng 2 RAM Vector trực tiếp mà không làm chậm đường nóng.
     */
    default boolean isLocalFast() {
        return false;
    }
}
